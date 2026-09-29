package com.smartanime.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smartanime.common.BizException;
import com.smartanime.dto.EpisodeDTO;
import com.smartanime.entity.Episode;
import com.smartanime.mapper.EpisodeMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * 剧集业务逻辑。
 *
 * <p>剧集的写入有两个入口：下载完成后的自动入库，以及用户手动标记已看。
 * 前者走 {@link #upsertFromImport} 做「存在则更新、不存在则插入」，
 * 因为同一个种子重新下载（补档、换字幕组重下）不应该在库里产生重复集。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EpisodeService {

    private final EpisodeMapper episodeMapper;
    private final AnimeService animeService;

    public List<EpisodeDTO> listByAnime(Long animeId) {
        // 先确认番剧存在，让「查不存在的番剧」返回 404 而不是空数组
        animeService.getOrThrow(animeId);
        return episodeMapper.selectList(new LambdaQueryWrapper<Episode>()
                        .eq(Episode::getAnimeId, animeId)
                        .orderByAsc(Episode::getEpisodeNo))
                .stream()
                .map(animeService::toEpisodeDto)
                .toList();
    }

    public Episode getOrThrow(Long id) {
        Episode episode = id == null ? null : episodeMapper.selectById(id);
        if (episode == null) {
            throw BizException.notFound("剧集不存在：" + id);
        }
        return episode;
    }

    /**
     * 标记已看 / 未看。
     *
     * <p>标记为「已看」时把进度直接写满：否则列表里会出现「已看但进度 12%」这种自相矛盾的状态。</p>
     */
    @Transactional
    public EpisodeDTO markWatched(Long id, Boolean watched, Integer progressSeconds) {
        Episode episode = getOrThrow(id);
        boolean target = watched != null && watched;
        episode.setWatched(target);
        if (target) {
            if (progressSeconds != null && progressSeconds > 0) {
                episode.setProgressSeconds(progressSeconds);
            } else if (episode.getDurationSeconds() != null && episode.getDurationSeconds() > 0) {
                episode.setProgressSeconds(episode.getDurationSeconds());
            }
        } else if (progressSeconds != null && progressSeconds > 0) {
            episode.setProgressSeconds(progressSeconds);
        }
        episodeMapper.updateById(episode);
        return animeService.toEpisodeDto(episode);
    }

    /**
     * 下载入库：按 (animeId, episodeNo) 幂等写入。
     *
     * <p>表上有 uk_anime_ep(anime_id, episode_no) 唯一键，所以这里必须「先查后写」，
     * 直接 insert 在重复下载时会撞唯一键报错。</p>
     */
    @Transactional
    public Episode upsertFromImport(Long animeId, BigDecimal episodeNo, String title,
                                    String filePath, Long fileSize, String torrentHash) {
        Episode existing = episodeMapper.selectOne(new LambdaQueryWrapper<Episode>()
                .eq(Episode::getAnimeId, animeId)
                .eq(Episode::getEpisodeNo, episodeNo)
                .last("LIMIT 1"));
        if (existing == null) {
            Episode episode = new Episode();
            episode.setAnimeId(animeId);
            episode.setEpisodeNo(episodeNo);
            episode.setTitle(title);
            episode.setFilePath(filePath);
            episode.setFileSize(fileSize);
            episode.setTorrentHash(torrentHash);
            episode.setStatus("READY");
            episode.setWatched(false);
            episode.setProgressSeconds(0);
            episodeMapper.insert(episode);
            return episode;
        }
        // 已存在：只更新「文件相关」字段，保留用户自己的观看状态与播放进度
        existing.setFilePath(filePath);
        existing.setFileSize(fileSize);
        existing.setTorrentHash(torrentHash);
        existing.setStatus("READY");
        if (existing.getTitle() == null || existing.getTitle().isBlank()) {
            existing.setTitle(title);
        }
        episodeMapper.updateById(existing);
        return existing;
    }

    /** 把某次下载对应的所有剧集标为下载中，让前端在文件落盘前就能看到进度入口 */
    @Transactional
    public void markDownloading(Long animeId, BigDecimal episodeNo, String torrentHash) {
        if (animeId == null) {
            return;
        }
        Episode existing = episodeMapper.selectOne(new LambdaQueryWrapper<Episode>()
                .eq(Episode::getAnimeId, animeId)
                .eq(Episode::getEpisodeNo, episodeNo)
                .last("LIMIT 1"));
        if (existing != null) {
            existing.setStatus("DOWNLOADING");
            existing.setTorrentHash(torrentHash);
            episodeMapper.updateById(existing);
            return;
        }
        Episode episode = new Episode();
        episode.setAnimeId(animeId);
        episode.setEpisodeNo(episodeNo);
        episode.setTorrentHash(torrentHash);
        episode.setStatus("DOWNLOADING");
        episode.setWatched(false);
        episode.setProgressSeconds(0);
        episodeMapper.insert(episode);
    }

    /** 记录播放进度，供播放接口复用 */
    @Transactional
    public void updateProgress(Episode episode, Integer progressSeconds, Integer durationSeconds) {
        if (progressSeconds != null && progressSeconds >= 0) {
            episode.setProgressSeconds(progressSeconds);
        }
        if (durationSeconds != null && durationSeconds > 0) {
            episode.setDurationSeconds(durationSeconds);
        }
        episodeMapper.updateById(episode);
    }

    /** 供下载入库判断「这个种子是否已经导入过」 */
    public long countByTorrentHash(String torrentHash) {
        if (torrentHash == null || torrentHash.isBlank()) {
            return 0;
        }
        return episodeMapper.selectCount(new LambdaQueryWrapper<Episode>()
                .eq(Episode::getTorrentHash, torrentHash));
    }

    /** 取某个种子对应的全部剧集，删除种子文件时要把它们回退成 MISSING */
    public List<Episode> listEntitiesByTorrentHash(String torrentHash) {
        if (torrentHash == null || torrentHash.isBlank()) {
            return List.of();
        }
        return episodeMapper.selectList(new LambdaQueryWrapper<Episode>()
                .eq(Episode::getTorrentHash, torrentHash.toLowerCase(java.util.Locale.ROOT)));
    }

    /** 直接更新实体（供下载模块在文件被删除后回退状态使用） */
    @Transactional
    public void updateRaw(Episode episode) {
        episodeMapper.updateById(episode);
    }

    /** 按番剧 + 集数定位剧集，供播放接口使用 */
    public Episode findByAnimeAndEpisodeNo(Long animeId, java.math.BigDecimal episodeNo) {
        if (animeId == null || episodeNo == null) {
            return null;
        }
        return episodeMapper.selectOne(new LambdaQueryWrapper<Episode>()
                .eq(Episode::getAnimeId, animeId)
                .eq(Episode::getEpisodeNo, episodeNo)
                .last("LIMIT 1"));
    }
}
