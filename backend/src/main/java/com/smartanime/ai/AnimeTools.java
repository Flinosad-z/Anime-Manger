package com.smartanime.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartanime.client.MikanTitleParser;
import com.smartanime.client.QBittorrentClient;
import com.smartanime.common.BizException;
import com.smartanime.common.PageResult;
import com.smartanime.dto.AnimeDTO;
import com.smartanime.dto.AnimeSaveRequest;
import com.smartanime.dto.DownloadRequest;
import com.smartanime.dto.DownloadTaskDTO;
import com.smartanime.dto.ImportResultDTO;
import com.smartanime.dto.PlayResultDTO;
import com.smartanime.dto.ResourceDTO;
import com.smartanime.service.AnimeService;
import com.smartanime.service.DownloadService;
import com.smartanime.service.PlayService;
import com.smartanime.service.ResourceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 暴露给大模型的工具集，对应规格文档 4.7 的工具清单。
 *
 * <p>设计取舍：所有工具返回<b>紧凑 JSON 字符串</b>而不是领域对象。
 * 直接返回对象会让 Spring AI 把整个 DTO（含 null 字段、内部 id）序列化进上下文，
 * 既浪费 token 又容易让模型抓错重点；手动挑选字段后，模型看到的就是它做决策真正需要的那些。</p>
 *
 * <p>另一个必须做的自我保护是「截断」：mikan 一次搜索最多返回 100 条，
 * 如果原样塞进上下文，几条工具调用就能把窗口顶满，模型反而会开始胡说。
 * 所以搜索类工具硬性限制返回条数，并在结果里明确告知被截断了。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AnimeTools {

    /** 单次搜索结果回传给模型的最大条数 */
    private static final int SEARCH_RESULT_LIMIT = 12;

    /** 单次下载状态回传给模型的最大条数 */
    private static final int DOWNLOAD_RESULT_LIMIT = 20;

    /** 单次列出的「未归类」任务上限，理由同 SEARCH_RESULT_LIMIT：别把窗口顶满 */
    private static final int UNCLASSIFIED_LIMIT = 20;

    /** 查重时翻多少部番剧去找同名。够本机单人使用；真正的判据应该是表上的唯一索引，那要改库 */
    private static final int SAME_NAME_SCAN_LIMIT = 200;

    /** 工具返回这个状态，表示「动作已登记、等用户在界面上确认」，不是做完了 */
    public static final String AWAITING_CONFIRMATION = "awaiting_confirmation";

    private final ResourceService resourceService;
    private final DownloadService downloadService;
    private final AnimeService animeService;
    private final PlayService playService;
    private final ObjectMapper objectMapper;
    private final PendingActionService pendingActionService;

    @Tool(name = "searchResources",
            description = "在蜜柑计划(mikan)搜索番剧资源。返回候选资源的 infoHash、标题、字幕组、集数、"
                    + "语言、分辨率、体积。用户想找番、想下载时先调用本工具拿到 infoHash。")
    public String searchResources(
            @ToolParam(description = "搜索关键词，通常是番剧的中文名，例如：葬送的芙莉莲") String keyword,
            @ToolParam(description = "分辨率偏好，例如 1080p、2160p；不确定就留空", required = false) String resolution,
            @ToolParam(description = "语言偏好，例如 简体、繁体、简繁；不确定就留空", required = false) String language,
            @ToolParam(description = "字幕组名称，例如 喵萌奶茶屋；不确定就留空", required = false) String subgroup) {
        try {
            // 取前 3 页的第一页即可：按发布时间倒序，最新资源对用户最有意义
            PageResult<ResourceDTO> page = resourceService.search(
                    keyword, resolution, language, subgroup, "date", 1, SEARCH_RESULT_LIMIT);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("keyword", keyword);
            payload.put("total", page.getTotal());
            payload.put("returned", page.getList().size());
            if (page.getTotal() > page.getList().size()) {
                payload.put("note", "结果过多，仅返回最新 " + page.getList().size() + " 条，可让用户补充筛选条件");
            }
            List<Map<String, Object>> items = new ArrayList<>();
            for (ResourceDTO dto : page.getList()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("infoHash", dto.getInfoHash());
                item.put("title", dto.getTitle());
                item.put("subgroup", dto.getSubgroup());
                item.put("episode", ResourceService.episodeText(dto.getEpisodeNo(), dto.getEpisodeRange()));
                item.put("language", dto.getLanguage());
                item.put("resolution", dto.getResolution());
                item.put("format", dto.getFormat());
                item.put("size", dto.getSizeText());
                item.put("inLibrary", dto.getInLibrary());
                items.add(item);
            }
            payload.put("items", items);
            return toJson(payload);
        } catch (Exception e) {
            return error("搜索失败", e);
        }
    }

    @Tool(name = "downloadResource",
            description = "把指定的资源提交到 qBittorrent 下载。infoHash 必须来自 searchResources 的返回结果。")
    public String downloadResource(
            @ToolParam(description = "资源的 infoHash，来自 searchResources 结果") String infoHash,
            @ToolParam(description = "把该资源归到哪部番剧的 ID；不确定就留空，留空后不会自动入库",
                    required = false) Long animeId) {
        try {
            DownloadRequest request = new DownloadRequest();
            request.setInfoHash(infoHash);
            request.setAnimeId(animeId);
            var submitted = downloadService.submit(request);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("success", true);
            payload.put("torrentHash", submitted.getTorrentHash());
            payload.put("taskId", submitted.getTaskId());
            payload.put("message", submitted.getMessage());
            return toJson(payload);
        } catch (Exception e) {
            return error("提交下载失败", e);
        }
    }

    @Tool(name = "listLibrary",
            description = "查询用户的番剧库。返回番剧 ID、名称、观看状态、已看集数/总集数。"
                    + "用户问「我有哪些番」「在看什么」时调用。")
    public String listLibrary(
            @ToolParam(description = "观看状态过滤：WATCHING/COMPLETED/PAUSED/DROPPED/PLANNED；不筛就留空",
                    required = false) String status) {
        try {
            PageResult<AnimeDTO> page = animeService.list(null, status, 1, 30);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("total", page.getTotal());
            List<Map<String, Object>> items = new ArrayList<>();
            for (AnimeDTO dto : page.getList()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("animeId", dto.getId());
                item.put("title", dto.getTitle());
                item.put("originalTitle", dto.getOriginalTitle());
                item.put("status", dto.getStatus());
                item.put("episodes", dto.getEpisodeCount());
                item.put("watched", dto.getWatchedCount());
                item.put("totalEpisodes", dto.getTotalEpisodes());
                items.add(item);
            }
            payload.put("items", items);
            return toJson(payload);
        } catch (Exception e) {
            return error("查询番剧库失败", e);
        }
    }

    @Tool(name = "playEpisode",
            description = "用 PotPlayer 播放某部番剧的某一集。需要番剧 ID 与集数。")
    public String playEpisode(
            @ToolParam(description = "番剧 ID，来自 listLibrary 结果") Long animeId,
            @ToolParam(description = "集数，例如 12 或 12.5") Double episodeNo) {
        try {
            BigDecimal no = BigDecimal.valueOf(episodeNo);
            PlayResultDTO result = playService.playByAnimeAndEpisode(animeId, no);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("success", result.getSuccess());
            payload.put("playerPath", result.getPlayerPath());
            payload.put("filePath", result.getFilePath());
            payload.put("message", result.getMessage());
            return toJson(payload);
        } catch (Exception e) {
            return error("播放失败", e);
        }
    }

    @Tool(name = "getDownloadStatus",
            description = "查询当前所有下载任务的进度、速度、状态与是否已入库。")
    public String getDownloadStatus() {
        try {
            List<DownloadTaskDTO> tasks = downloadService.list();
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("count", tasks.size());
            List<Map<String, Object>> items = new ArrayList<>();
            for (DownloadTaskDTO task : tasks) {
                if (items.size() >= DOWNLOAD_RESULT_LIMIT) {
                    break;
                }
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", task.getName());
                item.put("state", task.getStateText());
                item.put("progressPercent", task.getProgress() == null
                        ? 0 : Math.round(task.getProgress() * 100));
                item.put("sizeText", com.smartanime.client.MikanTitleParser.formatSize(task.getSizeBytes()));
                item.put("speedBytesPerSec", task.getDownloadSpeed());
                item.put("etaSeconds", task.getEta());
                item.put("imported", task.getImported());
                items.add(item);
            }
            payload.put("items", items);
            return toJson(payload);
        } catch (Exception e) {
            return error("查询下载状态失败", e);
        }
    }

    @Tool(name = "deleteDownload",
            description = "删除一个下载任务。**本工具不会真的删除**：它只登记一个待确认动作，"
                    + "返回 status=awaiting_confirmation，用户需要在界面上的确认卡片里点一下才会执行。"
                    + "拿到这个返回值时必须告诉用户「我没有直接删，界面上有一个确认按钮」，"
                    + "绝对不能说已经删除。")
    public String deleteDownload(
            @ToolParam(description = "下载任务的 torrentHash，来自 listUnclassifiedDownloads "
                    + "或 getDownloadStatus 的结果") String torrentHash,
            @ToolParam(description = "是否同时删除磁盘上已下载的文件。默认 false；"
                    + "只有用户明确说「连文件一起删」才传 true", required = false) Boolean deleteFiles) {
        try {
            boolean withFiles = Boolean.TRUE.equals(deleteFiles);
            // 先确认目标真的在。校验不通过就直接报错，不登记动作 ——
            // 否则用户会看到一张「删除一个不存在的任务」的卡片
            DownloadTaskDTO task = downloadService.detail(torrentHash);
            String size = com.smartanime.client.MikanTitleParser.formatSize(task.getSizeBytes());
            String summary = withFiles
                    ? "删除下载任务《" + task.getName() + "》，并删除磁盘文件"
                            + (size == null ? "" : "（约 " + size + "）")
                    : "删除下载任务《" + task.getName() + "》，保留磁盘文件";

            PendingAction pending = pendingActionService.register("deleteDownload",
                    Map.of("torrentHash", torrentHash, "deleteFiles", withFiles), summary);
            if (pending == null) {
                // 这一轮已经不在（客户端断开、闸门被还了回去，工具调用迟到）：动作没有登记成功。
                // 绝不能返回 awaiting_confirmation —— 那会让模型告诉用户「界面上有一张卡片」，
                // 而卡片永远不会出现。如实说这次没安排上，让用户再说一次。
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("success", false);
                payload.put("status", "not_registered");
                payload.put("error", "这次没能安排删除确认，请再说一次。");
                return toJson(payload);
            }

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("success", true);
            payload.put("status", AWAITING_CONFIRMATION);
            payload.put("confirmationId", pending.id());
            payload.put("summary", summary);
            payload.put("note", "还没有删除。请在回复里告诉用户去界面上的确认卡片点一下，不要说他删除了。");
            return toJson(payload);
        } catch (Exception e) {
            return error("删除下载任务失败", e);
        }
    }

    @Tool(name = "listUnclassifiedDownloads",
            description = "列出「已经下载完、但还没有归到任何番剧」的任务（下载页的「未归类」分组）。"
                    + "这些任务的文件一集都没有进番剧库。用户说「把没归类的合集归一下」时先调用它，"
                    + "从返回的 name 里看出是哪部番剧。")
    public String listUnclassifiedDownloads() {
        try {
            // 判据必须和前端 stores/downloads.ts 的 unclassified 一致：
            // animeId 为空 + 按 state 判定已下完，不能改成 progress >= 1（那会漏掉
            // 有文件没勾选、停在 0.99x 却已经 uploading 的种子）
            List<DownloadTaskDTO> tasks = downloadService.list().stream()
                    .filter(task -> task.getAnimeId() == null)
                    .filter(task -> QBittorrentClient.isCompleted(task.getState()))
                    .limit(UNCLASSIFIED_LIMIT)
                    .toList();
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("count", tasks.size());
            List<Map<String, Object>> items = new ArrayList<>();
            for (DownloadTaskDTO task : tasks) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("torrentHash", task.getTorrentHash());
                item.put("name", task.getName());
                item.put("state", task.getStateText());
                item.put("size", MikanTitleParser.formatSize(task.getSizeBytes()));
                item.put("imported", task.getImported());
                items.add(item);
            }
            payload.put("items", items);
            return toJson(payload);
        } catch (Exception e) {
            return error("查询未归类任务失败", e);
        }
    }

    @Tool(name = "createAnime",
            description = "新建一部番剧。本工具会先查重：库里已经有同名或同原名的番剧时不会新建，"
                    + "而是把已有的 animeId 返回给你（duplicated=true），这时应直接用它去归类。"
                    + "title 要从种子名里取：去掉字幕组、分辨率、集数区间、语言、编码这些噪声，"
                    + "例如 `[星空字幕组] 无职转生 / Mushoku Tensei [01-23合集][简日双语][1080P][MP4]` "
                    + "→ title=无职转生、originalTitle=Mushoku Tensei。拿不准就先问用户，不要猜。")
    public String createAnime(
            @ToolParam(description = "番剧的中文名") String title,
            @ToolParam(description = "原名 / 日文名，没有就留空", required = false) String originalTitle,
            @ToolParam(description = "简介，没有就留空", required = false) String summary) {
        try {
            String cleanTitle = title == null ? "" : title.trim();
            if (cleanTitle.isEmpty()) {
                return error("新建番剧失败", new BizException("番剧名不能为空"));
            }
            AnimeDTO same = findSameAnime(cleanTitle, originalTitle);
            if (same != null) {
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("success", true);
                payload.put("duplicated", true);
                payload.put("animeId", same.getId());
                payload.put("title", same.getTitle());
                payload.put("message", "库里已经有《" + same.getTitle() + "》，直接用它，没有新建。");
                return toJson(payload);
            }
            AnimeSaveRequest request = new AnimeSaveRequest();
            request.setTitle(cleanTitle);
            request.setOriginalTitle(blankToNull(originalTitle));
            request.setSummary(blankToNull(summary));
            AnimeDTO created = animeService.create(request);

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("success", true);
            payload.put("duplicated", false);
            payload.put("animeId", created.getId());
            payload.put("title", created.getTitle());
            payload.put("message", "已新建番剧《" + created.getTitle() + "》。");
            return toJson(payload);
        } catch (Exception e) {
            return error("新建番剧失败", e);
        }
    }

    @Tool(name = "classifyDownload",
            description = "把一个下载任务归到某部番剧下，并立刻尝试入库。"
                    + "torrentHash 来自 listUnclassifiedDownloads，animeId 来自 listLibrary 或 "
                    + "createAnime，两个都不能自己编。返回的 message 是后台实际发生的事，照它说。")
    public String classifyDownload(
            @ToolParam(description = "下载任务的 torrentHash") String torrentHash,
            @ToolParam(description = "要归到哪部番剧的 animeId") Long animeId) {
        try {
            ImportResultDTO result = downloadService.classify(torrentHash, animeId);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("success", true);
            payload.put("torrentHash", result.getTorrentHash());
            payload.put("animeId", result.getAnimeId());
            payload.put("animeTitle", result.getAnimeTitle());
            payload.put("importedEpisodes", result.getImportedEpisodes());
            payload.put("skipped", result.getSkipped());
            payload.put("message", result.getMessage());
            return toJson(payload);
        } catch (Exception e) {
            return error("归类失败", e);
        }
    }

    @Tool(name = "syncDownload",
            description = "手动把一个下载任务同步入库（把它的视频文件登记成剧集）。"
                    + "任务还没下载完、或者没关联番剧时不会入库，原因在返回的 message 里。")
    public String syncDownload(
            @ToolParam(description = "下载任务的 torrentHash") String torrentHash) {
        try {
            ImportResultDTO result = downloadService.sync(torrentHash);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("success", true);
            payload.put("torrentHash", result.getTorrentHash());
            payload.put("animeTitle", result.getAnimeTitle());
            payload.put("importedEpisodes", result.getImportedEpisodes());
            payload.put("skipped", result.getSkipped());
            payload.put("message", result.getMessage());
            return toJson(payload);
        } catch (Exception e) {
            return error("同步入库失败", e);
        }
    }

    /**
     * 在库里找一部「就是它」的番剧。
     *
     * <p>归一化（去空白 + 小写）后**只认完全相等**，不做包含匹配 ——
     * 包含会把《无职转生 第二季》误判成《无职转生》，于是第二季的合集被归到第一季名下，
     * 比建重复的番剧更难发现。</p>
     */
    private AnimeDTO findSameAnime(String title, String originalTitle) {
        String wantTitle = normalizeName(title);
        String wantOriginal = normalizeName(originalTitle);
        PageResult<AnimeDTO> page = animeService.list(null, null, 1, SAME_NAME_SCAN_LIMIT);
        for (AnimeDTO item : page.getList()) {
            if (!wantTitle.isEmpty() && normalizeName(item.getTitle()).equals(wantTitle)) {
                return item;
            }
            if (!wantOriginal.isEmpty() && normalizeName(item.getOriginalTitle()).equals(wantOriginal)) {
                return item;
            }
        }
        return null;
    }

    private static String normalizeName(String value) {
        return value == null ? "" : value.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /**
     * 把工具执行失败也变成一段「模型能读懂的结果」而不是抛异常。
     *
     * <p>抛异常会让整轮对话直接中断，而把错误文本交回模型，它还能向用户解释
     * 「刚才搜索失败了，可能是 mikan 被限流」或者换个关键词重试——体验差别很大。</p>
     */
    private String error(String action, Exception e) {
        String message = e instanceof BizException ? e.getMessage() : action + "：" + e.getMessage();
        log.warn("AI 工具执行失败 - {}：{}", action, message);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("success", false);
        payload.put("error", message);
        return toJson(payload);
    }

    private String toJson(Map<String, Object> payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (Exception e) {
            return "{\"success\":false,\"error\":\"结果序列化失败\"}";
        }
    }
}
