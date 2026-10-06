package com.smartanime.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smartanime.client.MikanTitleParser;
import com.smartanime.client.QBittorrentClient;
import com.smartanime.common.BizException;
import com.smartanime.config.AppProperties;
import com.smartanime.dto.DownloadRequest;
import com.smartanime.dto.DownloadSubmitDTO;
import com.smartanime.dto.DownloadTaskDTO;
import com.smartanime.dto.ImportResultDTO;
import com.smartanime.dto.QbTorrent;
import com.smartanime.dto.QbTorrentFile;
import com.smartanime.dto.TorrentFileDTO;
import com.smartanime.entity.Anime;
import com.smartanime.entity.DownloadTask;
import com.smartanime.entity.ResourceItem;
import com.smartanime.mapper.DownloadTaskMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 下载管理业务逻辑。
 *
 * <p>核心职责是把 qBittorrent 的「种子」翻译成本项目的「下载任务 + 剧集」：
 * 提交时落库一条任务，下载完成后把种子里的视频文件按集数登记成剧集，
 * 这样前端的番剧详情页才能正常显示「可播放」。</p>
 *
 * <p>实时字段（进度、速度、ETA、文件列表）一律现场向 qBittorrent 查询而不落库——
 * 它们每秒都在变，落库只会得到一份永远过期的快照。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DownloadService {

    /** 可播放的视频扩展名，规格文档 5.2 给出 */
    private static final Set<String> VIDEO_EXTENSIONS = Set.of(
            ".mkv", ".mp4", ".avi", ".mov", ".flv", ".wmv", ".ts", ".m2ts", ".rmvb", ".webm");

    /** 文件名里常见的位置型集数标记：[12] / 第12话 / - 12 / _12 */
    private static final Pattern EPISODE_IN_NAME = Pattern.compile(
            "\\[\\s*(\\d{1,3}(?:\\.\\d)?)\\s*]|第\\s*(\\d{1,3}(?:\\.\\d)?)\\s*[话話集]|[-_\\s]\\s*(\\d{1,3}(?:\\.\\d)?)\\s*\\[");

    /** qBittorrent 用 8640000（100 天）表示「预计时间无限」，直接透传会让前端显示成 100 天 */
    private static final long ETA_INFINITY_THRESHOLD = 7 * 24 * 3600L;

    /**
     * 删除后回查确认的尝试次数与间隔。
     *
     * <p>qBittorrent 的删除是同步把种子从会话里移除的，正常情况下第一次回查就查不到；
     * 多试两次只是为了挡住时序抖动，避免把「已经删掉了」误报成失败——
     * 那同样是在说假话，而且会让用户以为任务还在 qBittorrent 里。</p>
     */
    private static final int CONFIRM_ATTEMPTS = 3;

    private static final long CONFIRM_INTERVAL_MS = 200;

    private final QBittorrentClient qbittorrentClient;
    private final DownloadTaskMapper downloadTaskMapper;
    private final ResourceService resourceService;
    private final EpisodeService episodeService;
    private final AnimeService animeService;
    private final AppProperties properties;

    // ------------------------------------------------------------------
    // 提交下载
    // ------------------------------------------------------------------

    /**
     * 提交下载，对应 POST /api/resources/download。
     *
     * <p>流程是「先取磁力 → 再交给 qBittorrent → 最后落库」。落库放在最后，
     * 是为了避免 qBittorrent 拒绝添加（比如种子已存在）时库里留下一条永远不会动的任务。</p>
     */
    @Transactional
    public DownloadSubmitDTO submit(DownloadRequest request) {
        String infoHash = request.getInfoHash().trim().toLowerCase(Locale.ROOT);
        String magnet = resourceService.magnet(infoHash);

        String savePath = request.getSavePath() != null && !request.getSavePath().isBlank()
                ? request.getSavePath().trim()
                : properties.getQbittorrent().getSavePath();
        String category = properties.getQbittorrent().getCategory();

        qbittorrentClient.addTorrent(magnet, savePath, category);

        ResourceItem resource = resourceService.findByInfoHash(infoHash);
        DownloadTask task = downloadTaskMapper.selectOne(new LambdaQueryWrapper<DownloadTask>()
                .eq(DownloadTask::getInfohash, infoHash)
                .last("LIMIT 1"));
        if (task == null) {
            task = new DownloadTask();
            task.setInfohash(infoHash);
            task.setImported(false);
            task.setProgress(BigDecimal.ZERO);
        }
        task.setAnimeId(request.getAnimeId());
        task.setResourceId(resource == null ? null : resource.getId());
        task.setName(resource == null ? infoHash : resource.getTitle());
        task.setSavePath(savePath);
        task.setState("metaDL");
        if (task.getId() == null) {
            downloadTaskMapper.insert(task);
        } else {
            downloadTaskMapper.updateById(task);
        }

        // 如果用户在下单时已经指明了集数，先把剧集标成「下载中」，
        // 让详情页立刻有反馈，而不是等文件下完才出现条目
        if (request.getAnimeId() != null && request.getEpisodeNo() != null) {
            episodeService.markDownloading(request.getAnimeId(), request.getEpisodeNo(), infoHash);
        }

        DownloadSubmitDTO dto = new DownloadSubmitDTO();
        dto.setTorrentHash(infoHash);
        dto.setTaskId(task.getId());
        dto.setMessage("已提交到 qBittorrent");
        return dto;
    }

    // ------------------------------------------------------------------
    // 查询
    // ------------------------------------------------------------------

    /**
     * 任务列表（含实时进度）。
     *
     * <p>qBittorrent 不可达时降级为「只返回库里的状态」而不是整个接口报错：
     * 用户打开下载页时至少能看到自己提交过什么。</p>
     */
    public List<DownloadTaskDTO> list() {
        List<DownloadTask> tasks = downloadTaskMapper.selectList(
                new LambdaQueryWrapper<DownloadTask>().orderByDesc(DownloadTask::getCreatedAt));
        if (tasks.isEmpty()) {
            return List.of();
        }
        Map<String, QbTorrent> live = fetchLiveSafe();
        return tasks.stream().map(task -> toDto(task, live.get(task.getInfohash()), null)).toList();
    }

    public DownloadTaskDTO detail(String hash) {
        DownloadTask task = getOrThrow(hash);
        QbTorrent live = fetchLiveSafe().get(hash.toLowerCase(Locale.ROOT));
        List<TorrentFileDTO> files = List.of();
        try {
            files = listFileDtos(hash, live);
        } catch (Exception e) {
            log.warn("查询种子文件列表失败：{}：{}", hash, e.getMessage());
        }
        return toDto(task, live, files);
    }

    // ------------------------------------------------------------------
    // 手动同步 / 归类
    // ------------------------------------------------------------------

    /**
     * 手动把下载状态同步到剧集表，对应 POST /api/downloads/{hash}/sync。
     *
     * <p>返回的是「这次到底登记了几集」而不是任务对象。以前返回任务对象，
     * 前端拿不到任何结果字段，只能自己写一句「已同步到剧集表」兜底 ——
     * 于是任务未关联番剧、后端什么都没入库的时候，页面照样报同步成功。</p>
     */
    @Transactional
    public ImportResultDTO sync(String hash) {
        DownloadTask task = getOrThrow(hash);
        QbTorrent live = fetchLiveSafe().get(hash.toLowerCase(Locale.ROOT));
        if (live == null) {
            throw BizException.notFound("qBittorrent 中找不到该任务：" + hash);
        }
        refreshTask(task, live);
        return importTask(task, live);
    }

    /**
     * 把一个下载任务归到某部番剧下，并立刻尝试入库。
     * 对应 POST /api/downloads/{hash}/classify。
     *
     * <p>补的是「提交下载时选了『暂不关联（稍后在下载页处理）』」那个承诺 ——
     * 提交弹窗里一直有这一句，但在此之前下载页并没有任何办法去处理它。</p>
     *
     * <p>已经入库过的任务允许改归属，但**不会**把已登记的剧集搬到新番剧下：
     * 目标番剧很可能已经有同集数的剧集（唯一键 uk_anime_ep 会直接冲突），
     * 自动迁移会撞键报错或者悄悄弄丢数据。所以这里只改归属并如实说明，
     * 搬不搬由用户自己决定。</p>
     */
    @Transactional
    public ImportResultDTO classify(String hash, Long animeId) {
        // 番剧不存在时这里抛 404，避免写入一个指向空番剧的 anime_id
        Anime anime = animeService.getOrThrow(animeId);
        DownloadTask task = getOrThrow(hash);
        task.setAnimeId(anime.getId());
        downloadTaskMapper.updateById(task);

        QbTorrent live = fetchLiveSafe().get(hash.toLowerCase(Locale.ROOT));
        if (live == null) {
            // 用户可能在 qBittorrent 里删掉了种子。归属仍然记下来，但没法拿到文件列表，
            // 所以只能如实说「记下了归属、登记不了文件」，而不是报一个 404 把操作丢掉。
            log.info("归类时在 qBittorrent 中找不到种子：{}", hash);
            return buildResult(task, anime.getTitle(), 0, ImportSkip.TORRENT_MISSING);
        }
        refreshTask(task, live);
        return importTask(task, live);
    }

    /**
     * sync 与 classify 共用的入库判定，按「最该让用户知道的那一条」排序。
     *
     * <p>未关联番剧排在下载进度之前：它不会随下载完成而自己消失，
     * 而且必须由用户动手才能解决，先报它才是指向下一步的那句话。</p>
     */
    private ImportResultDTO importTask(DownloadTask task, QbTorrent live) {
        String title = animeTitle(task.getAnimeId());
        if (task.getAnimeId() == null) {
            return buildResult(task, null, 0, ImportSkip.NO_ANIME);
        }
        if (Boolean.TRUE.equals(task.getImported())) {
            return buildResult(task, title, 0, ImportSkip.ALREADY_IMPORTED);
        }
        if (!QBittorrentClient.isCompleted(live.getState())) {
            log.info("任务尚未完成，跳过入库：{}（{}）", task.getInfohash(), live.getState());
            return buildResult(task, title, 0, ImportSkip.NOT_COMPLETED);
        }
        ImportOutcome outcome = importEpisodes(task, live);
        return buildResult(task, title, outcome.episodes(), outcome.skip());
    }

    /** 取番剧标题用于提示文案；查不到就返回 null，让文案退回不带名字的说法 */
    private String animeTitle(Long animeId) {
        if (animeId == null) {
            return null;
        }
        try {
            Anime anime = animeService.getOrThrow(animeId);
            return anime.getTitle();
        } catch (Exception e) {
            log.debug("读取番剧标题失败：{}", animeId);
            return null;
        }
    }

    /**
     * 删除下载任务：先从 qBittorrent 删，<b>确认删掉了</b>才清理本地记录。
     *
     * <p>以前这里把 qBittorrent 抛出的异常整个吃掉，然后照样删掉本地记录并返回成功。
     * 而下载页的列表是从数据库读的，库里那行一没、页面上任务就消失了 ——
     * 于是出现「页面说删干净了，qBittorrent 里任务还在、文件也还在」，
     * 并且那条记录再也不会被任何地方管理到，成了孤儿。异常被吞掉还顺带销毁了唯一的证据，
     * 用户除了「它没删掉」之外什么也判断不出来。</p>
     *
     * <p>现在的判据是回查，不是响应码：删除接口不报错不等于删掉了 ——
     * qBittorrent 遇到它不认识的 hash 会静默忽略并返回 200，这种情况只有回查能发现。
     * 确认不了（qBittorrent 连不上）同样按失败处理，因为「不知道」不能报成「成功」。</p>
     *
     * <p>唯一仍然宽容的情况，是回查确认任务本来就不在 qBittorrent 里：
     * 用户的本意「让这条记录消失」已经达成，不该因为一句报错卡住他。</p>
     *
     * @param deleteFiles 是否同时删除已下载的文件。默认 false ——
     *                    误删种子只是重新下载，误删下好的几十 GB 视频是不可逆的
     */
    @Transactional
    public void delete(String hash, boolean deleteFiles) {
        DownloadTask task = findTask(hash);
        deleteFromQbittorrentOrThrow(hash, deleteFiles);
        if (deleteFiles) {
            // 走到这里说明文件确实被删了，对应剧集必须回到 MISSING，否则点播放会报「文件不存在」
            markEpisodesMissing(hash);
        }
        if (task != null) {
            downloadTaskMapper.deleteById(task.getId());
        }
    }

    /**
     * 只清掉本地记录，完全不碰 qBittorrent。
     *
     * <p>给「qBittorrent 已经不可用」（卸载了、换机器了、长期连不上）留的出口：
     * 那种情况下上面的删除会一直如实报失败，记录会永远留在下载页上。</p>
     *
     * <p>它 <b>不会</b> 动剧集状态：文件还在磁盘上，把剧集标成 MISSING 会让点播放报
     * 「文件不存在」，而文件其实好好的。</p>
     */
    @Transactional
    public void forget(String hash) {
        DownloadTask task = findTask(hash);
        if (task == null) {
            throw BizException.notFound("下载任务不存在：" + hash);
        }
        log.info("只清本地记录，不触碰 qBittorrent：{}", hash);
        downloadTaskMapper.deleteById(task.getId());
    }

    /**
     * 从 qBittorrent 删除并回查确认；没有确认到「任务已消失」就抛业务异常。
     *
     * <p>删除请求本身报错不代表没删掉（任务本来就不在时也会报错），所以无论请求成功与否
     * 都回查一次，让实际状态说话，而不是让响应码说话。</p>
     */
    private void deleteFromQbittorrentOrThrow(String hash, boolean deleteFiles) {
        String requestError = null;
        try {
            qbittorrentClient.deleteTorrents(List.of(hash), deleteFiles);
        } catch (Exception e) {
            requestError = e.getMessage();
            log.warn("从 qBittorrent 删除任务时报错，接下来回查确认是否真的删掉了：{}：{}", hash, requestError);
        }
        for (int attempt = 1; attempt <= CONFIRM_ATTEMPTS; attempt++) {
            List<QbTorrent> remaining;
            try {
                remaining = qbittorrentClient.listTorrents(hash);
            } catch (Exception e) {
                // 不知道就说不知道。这里若报成「任务仍然存在」是编事实，
                // 用户会去 qBittorrent 里找一个可能已经不存在的任务
                throw BizException.external("无法确认 qBittorrent 里的任务是否已删除："
                        + e.getMessage() + "。本地记录已保留，可等 qBittorrent 恢复后再试一次。");
            }
            if (remaining == null || remaining.isEmpty()) {
                return;
            }
            if (attempt < CONFIRM_ATTEMPTS) {
                sleepQuietly(CONFIRM_INTERVAL_MS);
            }
        }
        if (requestError != null) {
            throw BizException.external("从 qBittorrent 删除任务失败：" + requestError
                    + "。任务在 qBittorrent 里仍然存在，本地记录已保留。");
        }
        throw BizException.external("qBittorrent 没有真正删除这个任务（回查时它仍然存在）。"
                + "本地记录已保留。");
    }

    /** 回查之间短暂等待；被打断就按「还在」继续判断，不吞掉中断标志 */
    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** 按 hash 查本地任务记录；查不到返回 null，由调用方决定是宽容还是报错 */
    private DownloadTask findTask(String hash) {
        return downloadTaskMapper.selectOne(new LambdaQueryWrapper<DownloadTask>()
                .eq(DownloadTask::getInfohash, hash.toLowerCase(Locale.ROOT))
                .last("LIMIT 1"));
    }

    // ------------------------------------------------------------------
    // 自动入库
    // ------------------------------------------------------------------

    /**
     * 定时把已完成的下载登记成剧集。
     *
     * <p>之所以用轮询而不是等前端调 sync：用户提交完下载很可能关掉页面，
     * 而「下完自动入库」是规格里明确要求的体验，不能依赖前端还在轮询。</p>
     *
     * <p>只处理 imported=false 且已完成的任务，所以稳态下每轮几乎不产生查询开销。</p>
     */
    @Scheduled(initialDelay = 30_000, fixedDelay = 60_000)
    public void autoImportCompleted() {
        List<DownloadTask> pending = downloadTaskMapper.selectList(new LambdaQueryWrapper<DownloadTask>()
                .eq(DownloadTask::getImported, false));
        if (pending.isEmpty()) {
            return;
        }
        Map<String, QbTorrent> live = fetchLiveSafe();
        if (live.isEmpty()) {
            return;
        }
        for (DownloadTask task : pending) {
            QbTorrent torrent = live.get(task.getInfohash());
            if (torrent == null) {
                continue;
            }
            try {
                refreshTask(task, torrent);
                if (QBittorrentClient.isCompleted(torrent.getState())) {
                    importEpisodes(task, torrent);
                }
            } catch (Exception e) {
                log.warn("自动入库失败：{}：{}", task.getInfohash(), e.getMessage());
            }
        }
    }

    /**
     * 把种子里的视频文件登记为剧集。
     *
     * <p>绝对路径的拼法来自规格文档 5.2 的实测结论：
     * {@code content_path} 对单文件种子就是文件本身，对多文件种子是根目录，
     * 而文件列表里的 {@code name} 是种子内相对路径。</p>
     *
     * <p>返回「登记了几集」以及没登记时的原因，因为调用方要把这个数字讲给用户听。
     * 定时任务直接忽略返回值，手动同步与归类则用它生成提示。</p>
     */
    @Transactional
    public ImportOutcome importEpisodes(DownloadTask task, QbTorrent torrent) {
        if (Boolean.TRUE.equals(task.getImported())) {
            return new ImportOutcome(0, ImportSkip.ALREADY_IMPORTED);
        }
        if (task.getAnimeId() == null) {
            // 没有关联番剧就没法决定这些文件属于哪一部，跳过（不算失败，不置 imported）
            log.debug("任务未关联番剧，跳过自动入库：{}", task.getInfohash());
            return new ImportOutcome(0, ImportSkip.NO_ANIME);
        }
        List<QbTorrentFile> files;
        try {
            files = qbittorrentClient.listFiles(task.getInfohash());
        } catch (Exception e) {
            log.warn("获取种子文件列表失败，本轮跳过入库：{}：{}", task.getInfohash(), e.getMessage());
            return new ImportOutcome(0, ImportSkip.FILE_LIST_FAILED);
        }
        List<QbTorrentFile> videos = files.stream()
                .filter(file -> isVideo(file.getName()))
                .sorted(Comparator.comparing(QbTorrentFile::getName, this::naturalOrder))
                .toList();
        if (videos.isEmpty()) {
            log.info("任务中没有视频文件，标记为已处理：{}", task.getInfohash());
            task.setImported(true);
            downloadTaskMapper.updateById(task);
            return new ImportOutcome(0, ImportSkip.NO_VIDEO);
        }

        boolean singleFileTorrent = files.size() == 1;
        int index = 0;
        int registered = 0;
        for (QbTorrentFile video : videos) {
            index++;
            String absolutePath = resolveAbsolutePath(torrent.getContentPath(), video.getName(), singleFileTorrent);
            BigDecimal episodeNo = extractEpisodeNo(video.getName(), index);
            try {
                episodeService.upsertFromImport(task.getAnimeId(), episodeNo,
                        video.getName(), absolutePath, video.getSize(), task.getInfohash());
                registered++;
            } catch (Exception e) {
                log.warn("登记剧集失败：{} 第 {} 集：{}", task.getInfohash(), episodeNo, e.getMessage());
            }
        }
        task.setImported(true);
        downloadTaskMapper.updateById(task);
        animeService.refreshTotalEpisodes(task.getAnimeId());
        log.info("已把 {}/{} 个视频文件登记为剧集：{}", registered, videos.size(), task.getInfohash());
        return new ImportOutcome(registered, ImportSkip.NONE);
    }

    // ------------------------------------------------------------------
    // 入库结果：集数 + 为什么一集都没登记
    // ------------------------------------------------------------------

    /**
     * 入库「什么都没登记」时的原因。
     *
     * <p>{@code NONE} 表示真的登记了（或没有需要登记的文件），其余都表示跳过 ——
     * {@link #importMessage} 与 {@link #buildResult} 据此决定文案与 {@code skipped} 标志。
     * 把它们放在一起，是为了让「跳过了」这件事在类型上就说不成「成功了」。</p>
     */
    public enum ImportSkip {
        /** 没有跳过 */
        NONE,
        /** 任务还没下载完成 */
        NOT_COMPLETED,
        /** 没关联番剧，不知道该登记到哪一部 */
        NO_ANIME,
        /** 种子里没有视频文件 */
        NO_VIDEO,
        /** 读不到文件列表（qBittorrent 没正常返回） */
        FILE_LIST_FAILED,
        /** qBittorrent 里已经没有这个种子了 */
        TORRENT_MISSING,
        /** 此前已经入库过，本次没有新增 */
        ALREADY_IMPORTED
    }

    /** 入库的实际结果：登记了几集，或者为什么一集都没登记 */
    public record ImportOutcome(int episodes, ImportSkip skip) {
    }

    /**
     * 组装给前端的结果对象。
     *
     * <p>做成静态方法是为了能脱库测试 —— 这段逻辑的价值全在「别把跳过说成成功」，
     * 而它不需要数据库就能验证。</p>
     */
    static ImportResultDTO buildResult(DownloadTask task, String animeTitle, int episodes, ImportSkip skip) {
        ImportSkip reason = skip == null ? ImportSkip.NONE : skip;
        ImportResultDTO dto = new ImportResultDTO();
        dto.setTorrentHash(task.getInfohash());
        dto.setAnimeId(task.getAnimeId());
        dto.setAnimeTitle(animeTitle);
        dto.setImportedEpisodes(episodes);
        dto.setSkipped(reason != ImportSkip.NONE);
        dto.setMessage(importMessage(animeTitle, episodes, reason));
        return dto;
    }

    /**
     * 把入库结果写成一句能照着做的话。
     *
     * <p>这里最容易犯的错是「笼统地说同步成功」。下载页原来那句写死的
     * 「已同步到剧集表」就是这么来的：任务没关联番剧时后端一集都没入库，
     * 用户却得到一条成功提示，然后去番剧详情页翻不到，再回头怀疑种子。
     * 所以每个跳过原因都单独成句，并且一律不用「已登记 N 集」这种措辞。</p>
     */
    static String importMessage(String animeTitle, int episodes, ImportSkip skip) {
        String subject = animeTitle == null || animeTitle.isBlank() ? "该任务" : "《" + animeTitle + "》";
        return switch (skip == null ? ImportSkip.NONE : skip) {
            case NO_ANIME -> "未关联番剧，这次没有登记任何剧集。请先用「归类」把它归到一部番剧下，再入库。";
            case NOT_COMPLETED -> "任务还没下载完成，这次没有登记剧集。等它下完会自动入库，"
                    + "也可以下完后再点一次「同步入库」。";
            case NO_VIDEO -> "这个任务里没有视频文件，没有可登记的剧集。";
            case FILE_LIST_FAILED -> "读不到这个任务的文件列表（qBittorrent 没有正常返回），"
                    + "本次没有登记剧集，请稍后再试一次。";
            case TORRENT_MISSING -> "qBittorrent 里已经没有这个种子了，归属已经记了下来，"
                    + "但拿不到文件列表所以无法登记剧集；种子若已被删除，需要重新下载。";
            case ALREADY_IMPORTED -> "该任务此前已经入库过，本次没有新增剧集。"
                    + "已经登记过的剧集不会因归属变更自动迁移，需要的话请手动调整。";
            case NONE -> episodes > 0
                    ? "已登记 " + episodes + " 集到" + subject + "。"
                    : "没有登记到新的剧集。";
        };
    }

    /**
     * 拼接本地绝对路径。
     *
     * <p>单文件种子直接用 content_path；多文件种子用 content_path + 相对路径。
     * 分隔符按 content_path 自身的风格决定：Windows 下 qBittorrent 返回反斜杠，
     * 跟着它走能让入库结果与用户在资源管理器里看到的路径完全一致。</p>
     */
    private String resolveAbsolutePath(String contentPath, String relativeName, boolean singleFileTorrent) {
        if (contentPath == null || contentPath.isBlank()) {
            throw BizException.external("qBittorrent 未返回 content_path，无法定位视频文件");
        }
        String base = contentPath.replace('\\', '/');
        if (singleFileTorrent) {
            return toNativePath(base);
        }
        String joined = base.endsWith("/") ? base + relativeName : base + "/" + relativeName;
        return toNativePath(joined);
    }

    /** 统一成宿主平台的分隔符：Windows 用反斜杠，其他平台保持正斜杠 */
    private String toNativePath(String path) {
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        String normalized = path.replace('\\', '/');
        return windows ? normalized.replace('/', '\\') : normalized;
    }

    /**
     * 从文件名里抠集数。
     *
     * <p>先复用标题解析器（它能处理 {@code [12]} 这类规范标记），
     * 再用针对文件名的正则兜底（{@code 第12话}、{@code - 12 [}）。
     * 都失败时用文件在列表中的序号——顺序已经按自然序排过，基本等同于集数。</p>
     */
    private BigDecimal extractEpisodeNo(String fileName, int fallbackIndex) {
        if (fileName != null) {
            MikanTitleParser.ParsedTitle parsed = MikanTitleParser.parse(fileName);
            if (parsed.getEpisodeNo() != null) {
                return parsed.getEpisodeNo();
            }
            Matcher matcher = EPISODE_IN_NAME.matcher(fileName);
            if (matcher.find()) {
                for (int group = 1; group <= matcher.groupCount(); group++) {
                    if (matcher.group(group) != null) {
                        try {
                            return new BigDecimal(matcher.group(group));
                        } catch (NumberFormatException ignored) {
                            // 继续尝试下一个分组
                        }
                    }
                }
            }
        }
        return BigDecimal.valueOf(fallbackIndex);
    }

    /** 自然序比较，保证 "第2集" 排在 "第10集" 前面 */
    private int naturalOrder(String left, String right) {
        Matcher m1 = Pattern.compile("(\\d+)").matcher(left);
        Matcher m2 = Pattern.compile("(\\d+)").matcher(right);
        int last = 0;
        while (m1.find() && m2.find()) {
            String prefix1 = left.substring(last, m1.start());
            String prefix2 = right.substring(last, m2.start());
            int prefixCompare = prefix1.compareTo(prefix2);
            if (prefixCompare != 0) {
                return prefixCompare;
            }
            int numberCompare = Long.compare(Long.parseLong(m1.group(1)), Long.parseLong(m2.group(1)));
            if (numberCompare != 0) {
                return numberCompare;
            }
            last = m1.end();
        }
        return left.compareTo(right);
    }

    public static boolean isVideo(String fileName) {
        if (fileName == null) {
            return false;
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        return VIDEO_EXTENSIONS.stream().anyMatch(lower::endsWith);
    }

    // ------------------------------------------------------------------
    // 内部工具
    // ------------------------------------------------------------------

    private DownloadTask getOrThrow(String hash) {
        DownloadTask task = findTask(hash);
        if (task == null) {
            throw BizException.notFound("下载任务不存在：" + hash);
        }
        return task;
    }

    /** 向 qBittorrent 拉实时状态；失败返回空 Map，让上层走降级分支 */
    private Map<String, QbTorrent> fetchLiveSafe() {
        try {
            return qbittorrentClient.listTorrents().stream()
                    .collect(Collectors.toMap(
                            torrent -> torrent.getHash().toLowerCase(Locale.ROOT),
                            Function.identity(),
                            (left, right) -> left));
        } catch (Exception e) {
            log.warn("查询 qBittorrent 任务列表失败（降级为本地状态）：{}", e.getMessage());
            return Map.of();
        }
    }

    private List<TorrentFileDTO> listFileDtos(String hash, QbTorrent live) {
        List<QbTorrentFile> files = qbittorrentClient.listFiles(hash);
        boolean single = files.size() == 1;
        String contentPath = live == null ? null : live.getContentPath();
        List<TorrentFileDTO> result = new ArrayList<>(files.size());
        for (QbTorrentFile file : files) {
            TorrentFileDTO dto = new TorrentFileDTO();
            dto.setName(file.getName());
            dto.setSize(file.getSize());
            dto.setProgress(file.getProgress());
            dto.setVideo(isVideo(file.getName()));
            if (contentPath != null && !contentPath.isBlank()) {
                try {
                    dto.setAbsolutePath(resolveAbsolutePath(contentPath, file.getName(), single));
                } catch (Exception ignored) {
                    // content_path 缺失时只回显相对路径，不影响文件列表的展示
                }
            }
            result.add(dto);
        }
        return result;
    }

    /** 把实时状态写回任务行 */
    private void refreshTask(DownloadTask task, QbTorrent torrent) {
        task.setName(torrent.getName());
        task.setState(torrent.getState());
        task.setContentPath(torrent.getContentPath());
        task.setSizeBytes(torrent.getSize());
        if (torrent.getProgress() != null) {
            task.setProgress(BigDecimal.valueOf(torrent.getProgress()).setScale(4, RoundingMode.HALF_UP));
        }
        if (torrent.getSavePath() != null) {
            task.setSavePath(torrent.getSavePath());
        }
        downloadTaskMapper.updateById(task);
    }

    /** 文件被删除后把剧集回退为 MISSING，并清空文件路径 */
    private void markEpisodesMissing(String hash) {
        List<com.smartanime.entity.Episode> episodes = episodeService.listEntitiesByTorrentHash(hash);
        for (com.smartanime.entity.Episode episode : episodes) {
            episode.setStatus("MISSING");
            episode.setFilePath(null);
            episode.setFileSize(null);
            episodeService.updateRaw(episode);
        }
    }

    public DownloadTaskDTO toDto(DownloadTask task, QbTorrent live, List<TorrentFileDTO> files) {
        DownloadTaskDTO dto = new DownloadTaskDTO();
        dto.setId(task.getId());
        dto.setTorrentHash(task.getInfohash());
        dto.setAnimeId(task.getAnimeId());
        dto.setImported(task.getImported());

        String name = task.getName();
        String state = task.getState();
        double progress = task.getProgress() == null ? 0 : task.getProgress().doubleValue();
        long size = task.getSizeBytes() == null ? 0 : task.getSizeBytes();
        String contentPath = task.getContentPath();
        String savePath = task.getSavePath();

        if (live != null) {
            name = live.getName() != null ? live.getName() : name;
            state = live.getState() != null ? live.getState() : state;
            progress = live.getProgress() != null ? live.getProgress() : progress;
            size = live.getSize() != null ? live.getSize() : size;
            contentPath = live.getContentPath() != null ? live.getContentPath() : contentPath;
            savePath = live.getSavePath() != null ? live.getSavePath() : savePath;
        }

        dto.setName(name);
        dto.setState(state);
        dto.setStateText(QBittorrentClient.stateText(state));
        dto.setProgress(progress);
        dto.setSizeBytes(size);
        dto.setDownloadedBytes(Math.round(size * progress));
        dto.setContentPath(contentPath);
        dto.setSavePath(savePath);
        if (live != null) {
            dto.setDownloadSpeed(live.getDlSpeed());
            Long eta = live.getEta();
            dto.setEta(eta != null && eta >= 0 && eta <= ETA_INFINITY_THRESHOLD ? eta : null);
        }
        if (files != null) {
            dto.setFiles(files);
        } else {
            dto.setFiles(List.of());
        }
        return dto;
    }

    /** 某个 infoHash 是否已经在本地有可播放文件，供资源搜索标记「已入库」时复用 */
    public boolean hasLocalFiles(String hash) {
        return downloadTaskMapper.selectCount(new LambdaQueryWrapper<DownloadTask>()
                .eq(DownloadTask::getInfohash, hash.toLowerCase(Locale.ROOT))
                .eq(DownloadTask::getImported, true)) > 0;
    }

    /** 供订阅自动下载复用：避免同一集被重复提交 */
    public boolean alreadySubmitted(String hash) {
        return downloadTaskMapper.selectCount(new LambdaQueryWrapper<DownloadTask>()
                .eq(DownloadTask::getInfohash, hash.toLowerCase(Locale.ROOT))) > 0;
    }

    /** 判断某个路径当前是否真实存在，供播放接口给出更准确的错误信息 */
    public boolean existsOnDisk(String path) {
        try {
            return path != null && Files.isRegularFile(Paths.get(path));
        } catch (Exception e) {
            return false;
        }
    }

    /** 供健康检查使用：把 Set 转成可读清单 */
    public static Set<String> videoExtensions() {
        return new HashSet<>(VIDEO_EXTENSIONS);
    }
}
