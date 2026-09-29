package com.smartanime.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartanime.ai.AiAssistantService;
import com.smartanime.common.GlobalExceptionHandler;
import com.smartanime.dto.AiFilterRequest;
import com.smartanime.dto.AiFilterResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code POST /api/ai/filter} 的 HTTP 契约测试。
 *
 * <p>存在的直接原因：前端的 AI 筛选面板会调这个端点，而后端一度根本没有实现它——
 * 编译能过、测试能过，只有真跑起来点一下按钮才会发现 404。这类「两端口头约定、
 * 代码里无人校验」的缺口，只能靠一个真的发起 HTTP 请求的测试来堵。</p>
 *
 * <p>用 {@code standaloneSetup} 而不是 {@code @SpringBootTest}：这里要验证的是
 * 「路径 + 请求体 + 响应体形状」这一层，起整个 Spring 容器（还要 MySQL 和 Redis）
 * 既慢又没必要。Service 用 mock 顶掉，本测试不发任何真实网络请求。</p>
 */
class AiControllerFilterTest {

    private final AiAssistantService aiAssistantService = mock(AiAssistantService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new AiController(aiAssistantService))
            // 必须挂上全局异常处理器：真实部署里 HTTP 恒为 200、成败看 body.code，
            // 不挂的话校验失败会走 Spring 默认的 400，测出来的行为和线上不一致
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("POST /api/ai/filter 存在，且返回前端约定的字段")
    void filterEndpointReturnsFrontendContract() throws Exception {
        AiFilterResult stubbed = new AiFilterResult();
        stubbed.setKeyword("葬送的芙莉莲");
        stubbed.setResolution("1080p");
        stubbed.setLanguage("简体");
        stubbed.setSubgroup("喵萌奶茶屋");
        stubbed.setSort("size");
        stubbed.setExplain("已识别：1080p、简体字幕");
        when(aiAssistantService.parseFilter(any())).thenReturn(stubbed);

        String body = """
                {"keyword":"要简体 1080p，优先喵萌字幕组",
                 "animeKeyword":"葬送的芙莉莲",
                 "subgroups":["喵萌奶茶屋","桜都字幕组"]}
                """;

        String json = mockMvc.perform(post("/api/ai/filter")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode root = objectMapper.readTree(json);
        assertThat(root.path("code").asInt()).isZero();
        JsonNode data = root.path("data");
        // 逐个断言字段名，而不是断言整个 JSON 字符串：
        // 前端就是按这些 key 取值的，改名字必须让这个测试红掉
        assertThat(data.path("keyword").asText()).isEqualTo("葬送的芙莉莲");
        assertThat(data.path("resolution").asText()).isEqualTo("1080p");
        assertThat(data.path("language").asText()).isEqualTo("简体");
        assertThat(data.path("subgroup").asText()).isEqualTo("喵萌奶茶屋");
        assertThat(data.path("sort").asText()).isEqualTo("size");
        assertThat(data.path("explain").asText()).isNotBlank();
    }

    @Test
    @DisplayName("请求体里的上下文原样传给 Service，不会在中途丢掉")
    void filterEndpointPassesContextToService() throws Exception {
        when(aiAssistantService.parseFilter(any())).thenReturn(new AiFilterResult());

        String body = """
                {"keyword":"要简体 1080p",
                 "animeKeyword":"孤独摇滚",
                 "subgroups":["喵萌奶茶屋"]}
                """;

        mockMvc.perform(post("/api/ai/filter")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        ArgumentCaptor<AiFilterRequest> captor = ArgumentCaptor.forClass(AiFilterRequest.class);
        verify(aiAssistantService).parseFilter(captor.capture());
        AiFilterRequest captured = captor.getValue();
        assertThat(captured.getKeyword()).isEqualTo("要简体 1080p");
        assertThat(captured.getAnimeKeyword()).isEqualTo("孤独摇滚");
        assertThat(captured.getSubgroups()).containsExactly("喵萌奶茶屋");
    }

    @Test
    @DisplayName("keyword 为空时被拦住：HTTP 仍是 200，业务码非 0 并点名是哪个字段")
    void filterEndpointRejectsBlankKeyword() throws Exception {
        String json = mockMvc.perform(post("/api/ai/filter")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"keyword\":\"\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode root = objectMapper.readTree(json);
        assertThat(root.path("code").asInt()).isNotZero();
        assertThat(root.path("message").asText()).contains("keyword");
    }

    @Test
    @DisplayName("只传 keyword 也能工作：animeKeyword 与 subgroups 是可选的")
    void filterEndpointWorksWithKeywordOnly() throws Exception {
        AiFilterResult stubbed = new AiFilterResult();
        stubbed.setExplain("已识别：1080p");
        when(aiAssistantService.parseFilter(any())).thenReturn(stubbed);

        mockMvc.perform(post("/api/ai/filter")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"keyword\":\"1080p\"}"))
                .andExpect(status().isOk());

        ArgumentCaptor<AiFilterRequest> captor = ArgumentCaptor.forClass(AiFilterRequest.class);
        verify(aiAssistantService).parseFilter(captor.capture());
        assertThat(captor.getValue().getSubgroups()).isNull();
        assertThat(captor.getValue().getAnimeKeyword()).isNull();
    }
}
