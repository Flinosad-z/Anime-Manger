package com.smartanime.controller;

import com.smartanime.common.GlobalExceptionHandler;
import com.smartanime.entity.AppSetting;
import com.smartanime.mapper.AppSettingMapper;
import com.smartanime.service.PlayPreferenceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 两个偏好端点的行为守卫。
 *
 * <p>裸 MockMvc + **真**控制器 + **真** Service + 假 Mapper + 真全局异常处理器：
 * 走的是用户真会走到的那条路，只把库换掉。所以 body 形状、状态码、以及
 * 「非法值变成 code=400 的信封」这些都得真发生。</p>
 */
class PlayPreferenceControllerTest {

    private AppSettingMapper mapper;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mapper = mock(AppSettingMapper.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new PlayPreferenceController(new PlayPreferenceService(mapper)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private AppSetting row(String value) {
        AppSetting row = new AppSetting();
        row.setSettingKey(PlayPreferenceService.KEY);
        row.setSettingValue(value);
        return row;
    }

    @Test
    void GET回当前偏好() throws Exception {
        when(mapper.selectById(PlayPreferenceService.KEY)).thenReturn(row("potplayer"));

        mockMvc.perform(get("/api/play/preference"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.preference").value("potplayer"));
    }

    @Test
    void 表里还没有这一行时GET回auto() throws Exception {
        when(mapper.selectById(PlayPreferenceService.KEY)).thenReturn(null);

        mockMvc.perform(get("/api/play/preference"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.preference").value("auto"));
    }

    @Test
    void 库里是脏值时GET回auto() throws Exception {
        when(mapper.selectById(PlayPreferenceService.KEY)).thenReturn(row("???"));

        mockMvc.perform(get("/api/play/preference"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.preference").value("auto"));
    }

    @Test
    void PUT写成功并回归一化后的值() throws Exception {
        when(mapper.selectById(PlayPreferenceService.KEY)).thenReturn(null);

        mockMvc.perform(put("/api/play/preference")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preference\":\"Browser\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.preference").value("browser"));

        verify(mapper).insert(any(AppSetting.class));
    }

    @Test
    void PUT认不得的值回code400且HTTP仍是200() throws Exception {
        mockMvc.perform(put("/api/play/preference")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preference\":\"chrome\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value(containsString("auto")));

        verify(mapper, never()).insert(any(AppSetting.class));
        verify(mapper, never()).updateById(any(AppSetting.class));
    }

    @Test
    void PUT少了preference字段也回code400() throws Exception {
        mockMvc.perform(put("/api/play/preference")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void PUT空请求体回code400而不是500() throws Exception {
        mockMvc.perform(put("/api/play/preference").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value(containsString("auto")));
    }
}
