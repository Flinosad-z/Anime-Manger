package com.smartanime.controller;

import com.smartanime.common.R;
import com.smartanime.common.VideoStream;
import com.smartanime.dto.PlayFileRequest;
import com.smartanime.dto.PlayResultDTO;
import com.smartanime.dto.PlayStatusDTO;
import com.smartanime.dto.ProgressUpdateRequest;
import com.smartanime.service.PlayService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.file.Path;

/**
 * 播放接口，对应规格文档 4.5。
 */
@RestController
@RequestMapping("/api/play")
@RequiredArgsConstructor
public class PlayController {

    private final PlayService playService;

    /**
     * 浏览器播放用的视频流，对应规格 4.5。
     *
     * <p>这个端点**不套 R 信封** —— 它回的是字节，必须如实给 200 / 206 / 416。
     * HEAD 由这里自己判定，不依赖容器对 HEAD 的隐式处理（自己判定才能被测试断言到）。</p>
     */
    @GetMapping("/stream/{episodeId}")
    public void stream(@PathVariable Long episodeId,
                       @RequestHeader(value = HttpHeaders.RANGE, required = false) String range,
                       HttpServletRequest request,
                       HttpServletResponse response) throws IOException {
        Path file = playService.resolveEpisodeFile(episodeId);
        boolean writeBody = !HttpMethod.HEAD.matches(request.getMethod());
        VideoStream.write(file, range, writeBody, response);
    }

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
