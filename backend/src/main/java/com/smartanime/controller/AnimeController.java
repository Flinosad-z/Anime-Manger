package com.smartanime.controller;

import com.smartanime.common.PageResult;
import com.smartanime.common.R;
import com.smartanime.dto.AnimeDTO;
import com.smartanime.dto.AnimeDetailDTO;
import com.smartanime.dto.AnimeSaveRequest;
import com.smartanime.dto.StatusUpdateRequest;
import com.smartanime.service.AnimeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 番剧库接口，对应规格文档 4.1。
 *
 * <p>所有方法直接返回 {@link R}，HTTP 状态码恒为 200：本地工具没有第三方调用方，
 * 把业务错误塞进状态码只会让前端多写一层 try-catch。</p>
 */
@RestController
@RequestMapping("/api/animes")
@RequiredArgsConstructor
public class AnimeController {

    private final AnimeService animeService;

    @GetMapping
    public R<PageResult<AnimeDTO>> list(@RequestParam(required = false) String keyword,
                                        @RequestParam(required = false) String status,
                                        @RequestParam(defaultValue = "1") long page,
                                        @RequestParam(defaultValue = "20") long size) {
        return R.ok(animeService.list(keyword, status, page, size));
    }

    @PostMapping
    public R<AnimeDTO> create(@Valid @RequestBody AnimeSaveRequest request) {
        return R.ok(animeService.create(request));
    }

    /** 统计放在 /{id} 之前声明，语义更清晰（Spring 本身也优先匹配字面量路径） */
    @GetMapping("/stats")
    public R<Map<String, Object>> stats() {
        return R.ok(animeService.stats());
    }

    @GetMapping("/{id}")
    public R<AnimeDetailDTO> detail(@PathVariable Long id) {
        return R.ok(animeService.detail(id));
    }

    @PutMapping("/{id}")
    public R<AnimeDTO> update(@PathVariable Long id, @Valid @RequestBody AnimeSaveRequest request) {
        return R.ok(animeService.update(id, request));
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        animeService.delete(id);
        return R.ok();
    }

    @PatchMapping("/{id}/status")
    public R<AnimeDTO> updateStatus(@PathVariable Long id, @Valid @RequestBody StatusUpdateRequest request) {
        return R.ok(animeService.updateStatus(id, request.getStatus()));
    }
}
