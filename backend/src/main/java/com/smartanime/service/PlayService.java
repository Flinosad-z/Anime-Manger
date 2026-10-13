package com.smartanime.service;

import com.smartanime.client.PotPlayerLauncher;
import com.smartanime.common.BizException;
import com.smartanime.dto.PlayFileRequest;
import com.smartanime.dto.PlayResultDTO;
import com.smartanime.dto.PlayStatusDTO;
import com.smartanime.entity.Episode;
import com.smartanime.entity.PlayHistory;
import com.smartanime.mapper.PlayHistoryMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * 播放业务逻辑：拉起 PotPlayer、记录进度与观看历史。
 *
 * <p>播放本身是一次「进程启动」，后端无法得知播放器何时关闭、播放到哪。
 * 所以进度采用「前端在播放中/关闭时回报」的方式记录（PUT .../progress），
 * 这也是本地工具里最省事且足够准确的做法。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlayService {

    /** 进度超过片长的这个比例就自动标记为已看，避免看完一集还要手动点一下 */
    private static final double WATCHED_THRESHOLD = 0.95;

    private final PotPlayerLauncher potPlayerLauncher;
    private final EpisodeService episodeService;
    private final PlayHistoryMapper playHistoryMapper;

    /**
     * 播放某一集，对应 POST /api/play/episode/{episodeId}。
     *
     * <p>续播定位的策略：只有在「有进度」且「没看完」时才带 /seek。
     * 否则用户重看一集时会莫名其妙从中间开始。</p>
     */
    @Transactional
    public PlayResultDTO playEpisode(Long episodeId) {
        Episode episode = episodeService.getOrThrow(episodeId);
        if (episode.getFilePath() == null || episode.getFilePath().isBlank()) {
            throw BizException.notFound("该集还没有本地文件，请先下载");
        }

        Integer seek = null;
        Integer progress = episode.getProgressSeconds();
        Integer duration = episode.getDurationSeconds();
        if (progress != null && progress > 5 && !Boolean.TRUE.equals(episode.getWatched())) {
            if (duration == null || duration <= 0 || progress < duration * WATCHED_THRESHOLD) {
                seek = progress;
            }
        }

        PotPlayerLauncher.Played played = potPlayerLauncher.launch(
                episode.getFilePath(), seek, episode.getSubtitlePath());
        recordHistory(episode.getAnimeId(), episode.getId(), episode.getFilePath(),
                seek == null ? 0 : seek);

        PlayResultDTO result = new PlayResultDTO();
        result.setSuccess(true);
        result.setPlayerPath(played.playerPath());
        result.setFilePath(played.filePath());
        result.setMessage(seek == null ? "已启动播放" : "已从 " + PotPlayerLauncher.formatTime(seek) + " 续播");
        return result;
    }

    /**
     * 直接播放任意文件，对应 POST /api/play/file。
     *
     * <p>为「还没入库的散装文件」提供入口，因此不写播放记录——没有剧集 ID 可挂。</p>
     */
    public PlayResultDTO playFile(PlayFileRequest request) {
        PotPlayerLauncher.Played played = potPlayerLauncher.launch(
                request.getFilePath(), request.getSeek(), request.getSubtitlePath());
        PlayResultDTO result = new PlayResultDTO();
        result.setSuccess(true);
        result.setPlayerPath(played.playerPath());
        result.setFilePath(played.filePath());
        result.setMessage("已启动播放");
        return result;
    }

    /**
     * 记录播放进度，对应 PUT /api/play/episode/{episodeId}/progress。
     */
    @Transactional
    public void updateProgress(Long episodeId, Integer progressSeconds, Integer durationSeconds) {
        Episode episode = episodeService.getOrThrow(episodeId);
        episodeService.updateProgress(episode, progressSeconds, durationSeconds);
        recordHistory(episode.getAnimeId(), episode.getId(), episode.getFilePath(),
                progressSeconds == null ? 0 : progressSeconds);

        // 进度接近片长时自动标记已看，让番剧库的「已看集数」不用依赖手工操作
        Integer duration = durationSeconds != null ? durationSeconds : episode.getDurationSeconds();
        if (progressSeconds != null && duration != null && duration > 0
                && progressSeconds >= duration * WATCHED_THRESHOLD
                && !Boolean.TRUE.equals(episode.getWatched())) {
            episodeService.markWatched(episodeId, true, progressSeconds);
            log.debug("进度达到片长 {}%，自动标记为已看：{}", (int) (WATCHED_THRESHOLD * 100), episodeId);
        }
    }

    /**
     * 播放器可用性，对应 GET /api/play/status。
     *
     * <p>即使不可用也返回 code=0：这是「状态查询」而不是「操作」，
     * 前端需要根据 success 字段自己渲染提示，而不是把接口当成失败的调用。</p>
     */
    public PlayStatusDTO status() {
        PlayStatusDTO status = new PlayStatusDTO();
        status.setAvailable(potPlayerLauncher.isAvailable());
        status.setPlayerPath(potPlayerLauncher.locatePlayer().orElse(null));
        status.setMessage(potPlayerLauncher.describe());
        return status;
    }

    /**
     * 取这一集在磁盘上的文件，供 {@code GET /api/play/stream/{episodeId}} 使用。
     *
     * <p>只接受 episodeId、不接受任意路径：同样的能力挂在 episodeId 上，
     * 能读的是「已入库的文件」；挂在路径参数上，能读的是整块磁盘（规格 4.5）。</p>
     */
    public Path resolveEpisodeFile(Long episodeId) {
        Episode episode = episodeService.getOrThrow(episodeId);
        String filePath = episode.getFilePath();
        if (filePath == null || filePath.isBlank()) {
            throw BizException.notFound("该集还没有本地文件，请先下载");
        }
        Path path = Paths.get(filePath);
        if (!Files.isRegularFile(path)) {
            throw BizException.notFound("文件不在磁盘上了：" + filePath);
        }
        return path;
    }

    /** 按番剧 + 集数播放，供 AI 工具与其他 Service 调用 */
    @Transactional
    public PlayResultDTO playByAnimeAndEpisode(Long animeId, BigDecimal episodeNo) {
        Episode episode = episodeService.findByAnimeAndEpisodeNo(animeId, episodeNo);
        if (episode == null) {
            throw BizException.notFound("番剧 " + animeId + " 下没有第 " + episodeNo + " 集");
        }
        return playEpisode(episode.getId());
    }

    private void recordHistory(Long animeId, Long episodeId, String filePath, int progressSeconds) {
        PlayHistory history = new PlayHistory();
        history.setAnimeId(animeId);
        history.setEpisodeId(episodeId);
        history.setFilePath(filePath);
        history.setProgressSec(progressSeconds);
        playHistoryMapper.insert(history);
    }

    /** 最近播放记录，供后续「继续观看」入口使用 */
    public List<PlayHistory> recentHistory(int limit) {
        return playHistoryMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<PlayHistory>()
                .orderByDesc(PlayHistory::getPlayedAt)
                .last("LIMIT " + Math.max(1, Math.min(limit, 100))));
    }
}
