package com.smartanime.controller;

import com.smartanime.common.R;
import com.smartanime.dto.PlayPreferenceDTO;
import com.smartanime.service.PlayPreferenceService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 「默认播放方式」偏好的读写端点，对应规格 4.5。
 *
 * <p>单独一个控制器、不挂在 {@link PlayController} 下：那个类只依赖 {@code PlayService}，
 * 而它的流式测试是裸 MockMvc 手工 {@code new PlayController(playService)} 出来的，
 * 给它加一个构造参数就得连带改测试；偏好这件事与字节流本来也不是一类东西。</p>
 *
 * <p>非法值走 {@code BizException} → 全局兜底成 HTTP 200 + {@code code=400} 的信封，
 * 与项目「HTTP 恒 200、业务码看 body」的约定一致（规格 4.2）。</p>
 */
@RestController
@RequestMapping("/api/play/preference")
@RequiredArgsConstructor
public class PlayPreferenceController {

    private final PlayPreferenceService playPreferenceService;

    @GetMapping
    public R<PlayPreferenceDTO> get() {
        return R.ok(dto(playPreferenceService.current()));
    }

    /**
     * {@code required = false}：请求体整个缺失时也走我们自己的校验，
     * 好让 message 说的是「播放方式只能是…」而不是「请求体格式错误」。
     */
    @PutMapping
    public R<PlayPreferenceDTO> update(@RequestBody(required = false) PlayPreferenceDTO body) {
        return R.ok(dto(playPreferenceService.update(body == null ? null : body.getPreference())));
    }

    private PlayPreferenceDTO dto(String preference) {
        PlayPreferenceDTO dto = new PlayPreferenceDTO();
        dto.setPreference(preference);
        return dto;
    }
}
