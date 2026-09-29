package com.smartanime.controller;

import com.smartanime.common.R;
import com.smartanime.dto.PlayFileRequest;
import com.smartanime.dto.PlayResultDTO;
import com.smartanime.dto.PlayStatusDTO;
import com.smartanime.dto.ProgressUpdateRequest;
import com.smartanime.service.PlayService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 播放接口，对应规格文档 4.5。
 */
@RestController
@RequestMapping("/api/play")
@RequiredArgsConstructor
public class PlayController {

    private final PlayService playService;

    @PostMapping("/episode/{episodeId}")
    public R<PlayResultDTO> playEpisode(@PathVariable Long episodeId) {
        return R.ok(playService.playEpisode(episodeId));
    }

    @PostMapping("/file")
    public R<PlayResultDTO> playFile(@RequestBody PlayFileRequest request) {
        return R.ok(playService.playFile(request));
    }

    @PutMapping("/episode/{episodeId}/progress")
    public R<Void> updateProgress(@PathVariable Long episodeId,
                                  @RequestBody ProgressUpdateRequest request) {
        playService.updateProgress(episodeId, request.getProgressSeconds(), request.getDurationSeconds());
        return R.ok();
    }

    @GetMapping("/status")
    public R<PlayStatusDTO> status() {
        return R.ok(playService.status());
    }
}
