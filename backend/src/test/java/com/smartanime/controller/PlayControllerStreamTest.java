package com.smartanime.controller;

import com.smartanime.common.GlobalExceptionHandler;
import com.smartanime.service.PlayService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code GET/HEAD /api/play/stream/{episodeId}} 的 HTTP 契约测试。
 *
 * <p>存在的直接原因：这个端点**不套 R 信封**，回的是裸字节，状态码与响应头由
 * {@code VideoStream} 直接写进响应；而「HEAD 不写体、GET 写体」这件事由
 * {@code PlayController} 里那行 {@code writeBody = !HttpMethod.HEAD.matches(...)}
 * 决定。此前**全仓没有任何测试碰过 {@code PlayController}**——
 * {@code VideoStreamTest} 是把 {@code writeBody} 当**字面量**（{@code false}）
 * 传给 {@code VideoStream.write} 的，从不经过控制器。于是那行判定去掉 {@code !}
 * 也测不出来（把 {@code writeBody} 恒写成 false，{@code VideoStreamTest} 仍全绿）。
 * 这类「代码里无人校验的端点契约」，只能靠一个真的经过控制器、发一次 HTTP 请求、
 * 断言响应体的测试来堵。</p>
 *
 * <p>用 {@code standaloneSetup} 而不是 {@code @SpringBootTest}：这里要验证的是
 * 「请求方法（HEAD/GET）+ Range 头 → 状态码 + 响应头 + 响应体形状」这一层，起整个
 * Spring 容器（还要 MySQL 和 Redis）既慢又没必要。Service 用 mock 顶掉，
 * 媒体文件用 {@code @TempDir} 现造，本测试不发任何真实网络请求。</p>
 */
class PlayControllerStreamTest {

    @TempDir
    Path dir;

    private final PlayService playService = mock(PlayService.class);

    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new PlayController(playService))
            // 必须挂上全局异常处理器：真实部署里 HTTP 恒为 200、成败看 body.code，
            // 不挂的话端点抛出的异常会走 Spring 默认的 500，测出来的行为和线上不一致
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    private Path episodeFile;

    @BeforeEach
    void setUp() throws IOException {
        episodeFile = dir.resolve("EP.mp4");
        byte[] bytes = new byte[2048];
        // 用 i % 251 而不是全 0，是为了让「长度对、内容错」这件事将来有得比；本文件当前只比对状态码/响应头与长度，不比较内容
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) (i % 251);
        }
        Files.write(episodeFile, bytes);
        when(playService.resolveEpisodeFile(7L)).thenReturn(episodeFile);
    }

    @Test
    void HEAD只给头不给体() throws Exception {
        MvcResult result = mockMvc.perform(head("/api/play/stream/7"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_LENGTH, "2048"))
                .andExpect(header().string(HttpHeaders.ACCEPT_RANGES, "bytes"))
                .andReturn();

        // 主断言：控制器判出 HEAD 后 writeBody=false，一个体的字节都不许写。
        // 这行判定去掉 ! 后，这里会读到 2048 字节 —— 那就是它变红的方式。
        assertThat(result.getResponse().getContentAsByteArray()).isEmpty();
    }

    @Test
    void GET无Range时给全量体() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/play/stream/7"))
                .andExpect(status().isOk())
                .andReturn();

        // GET 的体是这行判定承重的那一半：去掉 ! 会让 GET 也变成不写体，浏览器的
        // 每个流请求都会被挂死，所以这里必须读到完整的 2048 字节
        assertThat(result.getResponse().getContentAsByteArray()).hasSize(2048);
    }

    @Test
    void GET带Range时透传并只给该段() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/play/stream/7")
                        .header(HttpHeaders.RANGE, "bytes=0-1023"))
                .andExpect(status().isPartialContent())
                .andExpect(header().string(HttpHeaders.CONTENT_RANGE, "bytes 0-1023/2048"))
                .andReturn();

        assertThat(result.getResponse().getContentAsByteArray()).hasSize(1024);
    }
}
