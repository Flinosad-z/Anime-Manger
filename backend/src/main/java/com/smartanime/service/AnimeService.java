package com.smartanime.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.smartanime.common.BizException;
import com.smartanime.common.PageResult;
import com.smartanime.common.PlaybackDefault;
import com.smartanime.common.SubtitleFinder;
import com.smartanime.dto.AnimeDTO;
import com.smartanime.dto.AnimeDetailDTO;
import com.smartanime.dto.AnimeSaveRequest;
import com.smartanime.dto.EpisodeDTO;
import com.smartanime.entity.Anime;
import com.smartanime.entity.Episode;
import com.smartanime.mapper.AnimeMapper;
import com.smartanime.mapper.EpisodeMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 番剧库业务逻辑。
 *
 * <p>列表接口一次性聚合每部番剧的剧集数 / 已看数：海报墙每张卡片都要显示进度条，
 * 逐部去查会退化成一个 N+1 查询，在个人库里几百部番剧时已经能明显感觉到卡顿。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AnimeService {

    /** 规格文档 4.1 定义的合法观看状态 */
    private static final Set<String> VALID_STATUS =
            Set.of("WATCHING", "COMPLETED", "PAUSED", "DROPPED", "PLANNED");

    private final AnimeMapper animeMapper;
    private final EpisodeMapper episodeMapper;
    private final PlayPreferenceService playPreferenceService;

    // ------------------------------------------------------------------
    // 查询
    // ------------------------------------------------------------------

    public PageResult<AnimeDTO> list(String keyword, String status, long pageNo, long size) {
        LambdaQueryWrapper<Anime> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(Anime::getTitle, kw).or().like(Anime::getOriginalTitle, kw));
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(Anime::getStatus, status.trim().toUpperCase());
        }
        wrapper.orderByDesc(Anime::getCreatedAt);

        Page<Anime> page = animeMapper.selectPage(new Page<>(pageNo, size), wrapper);
        List<AnimeDTO> list = toDtoList(page.getRecords());
        return PageResult.of(page.getTotal(), page.getCurrent(), page.getSize(), list);
    }

    public AnimeDetailDTO detail(Long id) {
        Anime anime = getOrThrow(id);
        AnimeDetailDTO dto = new AnimeDetailDTO();
        BeanUtils.copyProperties(anime, dto);

        List<Episode> episodes = episodeMapper.selectList(new LambdaQueryWrapper<Episode>()
                .eq(Episode::getAnimeId, id)
                .orderByAsc(Episode::getEpisodeNo));
        dto.setEpisodes(episodes.stream().map(this::toEpisodeDto).toList());
        dto.setEpisodeCount(episodes.size());
        dto.setWatchedCount((int) episodes.stream().filter(e -> Boolean.TRUE.equals(e.getWatched())).count());
        return dto;
    }

    public Anime getOrThrow(Long id) {
        Anime anime = id == null ? null : animeMapper.selectById(id);
        if (anime == null) {
            throw BizException.notFound("番剧不存在：" + id);
        }
        return anime;
    }

    /**
     * 统计概览，对应 GET /api/animes/stats。
     *
     * <p>用 LinkedHashMap 保证返回字段顺序稳定，前端调试时看到的 JSON 每次都一样。</p>
     */
    public Map<String, Object> stats() {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("total", animeMapper.selectCount(null));
        stats.put("watching", countByStatus("WATCHING"));
        stats.put("completed", countByStatus("COMPLETED"));
        stats.put("paused", countByStatus("PAUSED"));
        stats.put("planned", countByStatus("PLANNED"));
        stats.put("dropped", countByStatus("DROPPED"));
        stats.put("totalEpisodes", episodeMapper.selectCount(null));
        stats.put("watchedEpisodes", episodeMapper.selectCount(
                new LambdaQueryWrapper<Episode>().eq(Episode::getWatched, true)));
        return stats;
    }

    private Long countByStatus(String status) {
        return animeMapper.selectCount(new LambdaQueryWrapper<Anime>().eq(Anime::getStatus, status));
    }

    // ------------------------------------------------------------------
    // 写入
    // ------------------------------------------------------------------

    @Transactional
    public AnimeDTO create(AnimeSaveRequest request) {
        Anime anime = new Anime();
        BeanUtils.copyProperties(request, anime);
        anime.setId(null);
        anime.setStatus(normalizeStatus(request.getStatus(), "PLANNED"));
        anime.setTotalEpisodes(request.getTotalEpisodes() == null ? 0 : request.getTotalEpisodes());
        animeMapper.insert(anime);
        return toDtoList(List.of(anime)).get(0);
    }

    @Transactional
    public AnimeDTO update(Long id, AnimeSaveRequest request) {
        Anime existing = getOrThrow(id);
        // 用请求覆盖业务字段，但 id / deleted / 创建时间必须保持库内原值
        BeanUtils.copyProperties(request, existing);
        existing.setId(id);
        if (request.getStatus() != null && !request.getStatus().isBlank()) {
            existing.setStatus(normalizeStatus(request.getStatus(), existing.getStatus()));
        }
        animeMapper.updateById(existing);
        return toDtoList(List.of(existing)).get(0);
    }

    @Transactional
    public void delete(Long id) {
        getOrThrow(id);
        // 逻辑删除番剧，同时把它的剧集一并删掉——否则剧集会变成孤儿数据，
        // 统计里的总集数会一直包含已经不存在的番剧
        animeMapper.deleteById(id);
        episodeMapper.delete(new LambdaQueryWrapper<Episode>().eq(Episode::getAnimeId, id));
    }

    @Transactional
    public AnimeDTO updateStatus(Long id, String status) {
        Anime anime = getOrThrow(id);
        anime.setStatus(normalizeStatus(status, anime.getStatus()));
        animeMapper.updateById(anime);
        return toDtoList(List.of(anime)).get(0);
    }

    private String normalizeStatus(String status, String fallback) {
        if (status == null || status.isBlank()) {
            return fallback;
        }
        String upper = status.trim().toUpperCase();
        if (!VALID_STATUS.contains(upper)) {
            throw new BizException("观看状态不合法：" + status + "，可选值 " + VALID_STATUS);
        }
        return upper;
    }

    // ------------------------------------------------------------------
    // 展示辅助
    // ------------------------------------------------------------------

    /** 批量把实体转成 DTO，并一次性补齐每部番剧的剧集统计 */
    public List<AnimeDTO> toDtoList(List<Anime> animes) {
        if (animes == null || animes.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, int[]> counts = countEpisodes(
                animes.stream().map(Anime::getId).filter(java.util.Objects::nonNull).collect(Collectors.toList()));
        List<AnimeDTO> result = new ArrayList<>(animes.size());
        for (Anime anime : animes) {
            AnimeDTO dto = new AnimeDTO();
            BeanUtils.copyProperties(anime, dto);
            int[] pair = counts.getOrDefault(anime.getId(), new int[]{0, 0});
            dto.setEpisodeCount(pair[0]);
            dto.setWatchedCount(pair[1]);
            result.add(dto);
        }
        return result;
    }

    /**
     * 剧集实体 → 响应对象。
     *
     * <p>外接字幕与默认播放方式都**在这里现算**，不落库：磁盘是唯一的事实源，
     * 用户在资源管理器里挪一下字幕文件，下一次取剧集列表就跟着变。写库方案下
     * 老库会永远停在 null —— 入库路径对已入库的任务直接返回 ALREADY_IMPORTED，
     * 改不动已经登记过的那些集（规格 4.2）。</p>
     */
    public EpisodeDTO toEpisodeDto(Episode episode) {
        EpisodeDTO dto = new EpisodeDTO();
        BeanUtils.copyProperties(episode, dto);
        dto.setSubtitlePath(SubtitleFinder.find(episode.getFilePath()));
        // 偏好放到这里读、不缓存（规格 4.5）：一次主键点查的代价，比上面那次目录扫描小得多，
        // 而缓存的代价是「改了偏好没生效」这类查不出来的问题。
        // 放在 toEpisodeDto 里而不是调用方，是因为 EpisodeService 也走这个方法。
        String preference = playPreferenceService.current();
        dto.setPlaybackMode(PlaybackDefault.mode(dto.getSubtitlePath(), preference));
        dto.setPlaybackReason(PlaybackDefault.reason(dto.getSubtitlePath(), preference));
        return dto;
    }

    /**
     * 按番剧 ID 聚合剧集数与已看数。
     *
     * <p>把两次 count 合并成一条 GROUP BY 查询：剧集表在追番多年后会有上万行，
     * 逐部两次 count 的代价远高于一次分组聚合。</p>
     */
    private Map<Long, int[]> countEpisodes(List<Long> animeIds) {
        Map<Long, int[]> counts = new HashMap<>();
        if (animeIds == null || animeIds.isEmpty()) {
            return counts;
        }
        QueryWrapper<Episode> wrapper = new QueryWrapper<>();
        wrapper.select("anime_id AS animeId",
                        "COUNT(*) AS totalCnt",
                        "SUM(CASE WHEN watched = 1 THEN 1 ELSE 0 END) AS watchedCnt")
                .in("anime_id", animeIds)
                .groupBy("anime_id");
        for (Map<String, Object> row : episodeMapper.selectMaps(wrapper)) {
            Object idValue = row.get("animeId");
            if (idValue == null) {
                continue;
            }
            long animeId = ((Number) idValue).longValue();
            int total = row.get("totalCnt") == null ? 0 : ((Number) row.get("totalCnt")).intValue();
            int watched = row.get("watchedCnt") == null ? 0 : ((Number) row.get("watchedCnt")).intValue();
            counts.put(animeId, new int[]{total, watched});
        }
        return counts;
    }

    /**
     * 依据剧集表刷新番剧的总集数。
     *
     * <p>下载入库后调用：如果用户没手工填总集数（保持 0），就用已入库的集数补齐，
     * 这样详情页的「12 / 28」至少有分母可显示。</p>
     */
    @Transactional
    public void refreshTotalEpisodes(Long animeId) {
        Anime anime = animeMapper.selectById(animeId);
        if (anime == null) {
            return;
        }
        Long count = episodeMapper.selectCount(new LambdaQueryWrapper<Episode>().eq(Episode::getAnimeId, animeId));
        if (anime.getTotalEpisodes() == null || anime.getTotalEpisodes() < count) {
            anime.setTotalEpisodes(count.intValue());
            animeMapper.updateById(anime);
        }
    }
}
