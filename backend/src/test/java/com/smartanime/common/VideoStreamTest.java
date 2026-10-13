package com.smartanime.common;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 守着规格 4.5 的 Range 行为表。
 *
 * 为什么必须断言**字节内容**而不只是长度：起点写错一个字节，长度仍然对。
 * 「bytes=1024-」那条就是专门盯偏移的（长度对、起点错是这里最容易犯的错）。
 */
class VideoStreamTest {

    @TempDir
    Path dir;

    /** 用 i % 251 而不是全 0，否则「切片起点错」会被自身比对的相等掩盖 */
    private Path media(String name, int size) throws IOException {
        Path file = dir.resolve(name);
        byte[] bytes = new byte[size];
        for (int i = 0; i < size; i++) {
            bytes[i] = (byte) (i % 251);
        }
        Files.write(file, bytes);
        return file;
    }

    private MockHttpServletResponse call(Path file, String range, boolean body) throws IOException {
        MockHttpServletResponse response = new MockHttpServletResponse();
        VideoStream.write(file, range, body, response);
        return response;
    }

    @Test
    void 无Range时回200全量并声明支持Range() throws IOException {
        Path file = media("EP.mp4", 2048);
        MockHttpServletResponse response = call(file, null, true);

        assertEquals(200, response.getStatus());
        assertEquals("bytes", response.getHeader("Accept-Ranges"));
        assertEquals(2048L, response.getContentLengthLong());
        assertArrayEquals(Files.readAllBytes(file), response.getContentAsByteArray());
    }

    @Test
    void 带Range时回206并只给那一段() throws IOException {
        Path file = media("EP.mp4", 2048);
        MockHttpServletResponse response = call(file, "bytes=0-1023", true);

        assertEquals(206, response.getStatus());
        assertEquals("bytes 0-1023/2048", response.getHeader("Content-Range"));
        assertEquals(1024L, response.getContentLengthLong());
        assertEquals(1024, response.getContentAsByteArray().length);
    }

    @Test
    void 后半段的起点必须真的对() throws IOException {
        Path file = media("EP.mp4", 2048);
        byte[] whole = Files.readAllBytes(file);
        MockHttpServletResponse response = call(file, "bytes=1024-2047", true);

        assertEquals(206, response.getStatus());
        assertEquals("bytes 1024-2047/2048", response.getHeader("Content-Range"));
        byte[] expected = new byte[1024];
        System.arraycopy(whole, 1024, expected, 0, 1024);
        assertArrayEquals(expected, response.getContentAsByteArray(),
                "长度对但起点错，只有比对字节才抓得住");
    }

    @Test
    void 开区间到文件末尾() throws IOException {
        Path file = media("EP.mp4", 2048);
        MockHttpServletResponse response = call(file, "bytes=2040-", true);

        assertEquals(206, response.getStatus());
        assertEquals("bytes 2040-2047/2048", response.getHeader("Content-Range"));
        assertEquals(8L, response.getContentLengthLong());
    }

    @Test
    void 后缀Range取文件末尾N字节() throws IOException {
        Path file = media("EP.mp4", 2048);
        MockHttpServletResponse response = call(file, "bytes=-100", true);

        assertEquals(206, response.getStatus());
        assertEquals("bytes 1948-2047/2048", response.getHeader("Content-Range"));
        assertEquals(100L, response.getContentLengthLong());
    }

    @Test
    void 越界回416并如实报总长() throws IOException {
        Path file = media("EP.mp4", 2048);
        MockHttpServletResponse response = call(file, "bytes=9999-", true);

        assertEquals(416, response.getStatus());
        assertEquals("bytes */2048", response.getHeader("Content-Range"));
        assertEquals(0, response.getContentAsByteArray().length, "416 不能带响应体");
    }

    @Test
    void 畸形Range也回416而不是抛异常() throws IOException {
        Path file = media("EP.mp4", 2048);
        MockHttpServletResponse response = call(file, "bytes=abc", true);
        assertEquals(416, response.getStatus());
    }

    @Test
    void HEAD只给头不给体() throws IOException {
        Path file = media("EP.mp4", 2048);
        MockHttpServletResponse response = call(file, null, false);

        assertEquals(200, response.getStatus());
        assertEquals(2048L, response.getContentLengthLong());
        assertEquals("bytes", response.getHeader("Accept-Ranges"));
        assertEquals(0, response.getContentAsByteArray().length);
    }

    @Test
    void 内容类型按扩展名映射不做能不能播的判断() {
        assertEquals("video/mp4", VideoStream.contentTypeOf("EP01.mp4"));
        assertEquals("video/mp4", VideoStream.contentTypeOf("EP01.M4V"));
        assertEquals("video/webm", VideoStream.contentTypeOf("EP01.webm"));
        assertEquals("video/quicktime", VideoStream.contentTypeOf("EP01.mov"));
        assertEquals("application/octet-stream", VideoStream.contentTypeOf("EP01.mkv"),
                "给 MKV 编一个 video/* 不会让它变得能播（规格 4.5）");
        assertEquals("application/octet-stream", VideoStream.contentTypeOf("EP01.avi"));
        assertEquals("application/octet-stream", VideoStream.contentTypeOf("EP01"));
    }
}
