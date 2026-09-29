package com.smartanime.controller;

import com.smartanime.common.R;
import com.smartanime.dto.EpisodeDTO;
import com.smartanime.dto.WatchedUpdateRequest;
import com.smartanime.service.EpisodeService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 剧集接口，对应规格文档 4.2。
 *
 * <p>剧集列表挂在番剧下面（/api/animes/{animeId}/episodes），
 * 而单个剧集的写操作走独立路径（/api/episodes/{id}）——因为「标记已看」发生时，
 * 前端通常只有剧集 ID，手上并没有它属于哪部番剧。</p>
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class EpisodeController {

    private final EpisodeService episodeService;

    @GetMapping("/animes/{animeId}/episodes")
    public R<List<EpisodeDTO>> list(@PathVariable Long animeId) {
        return R.ok(episodeService.listByAnime(animeId));
    }

    @PatchMapping("/episodes/{id}/watched")
    public R<EpisodeDTO> markWatched(@PathVariable Long id, @RequestBody WatchedUpdateRequest request) {
        return R.ok(episodeService.markWatched(id, request.getWatched(), request.getProgressSeconds()));
    }
}
