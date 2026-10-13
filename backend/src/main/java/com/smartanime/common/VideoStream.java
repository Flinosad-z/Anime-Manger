package com.smartanime.common;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourceRegion;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.http.MediaType;
import org.springframework.util.StreamUtils;

import jakarta.servlet.http.HttpServletResponse;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 把文件的某一段写进响应，对应规格 4.5 的 Range 行为表。
 *
 * <p>直接用 {@code ResourceRegion} 算范围、用 {@code StreamUtils.copyRange} 输送，
 * 而不是读进内存，也不去猜 {@code ResourceRegionHttpMessageConverter} 会给出什么状态码 ——
 * 状态码与响应头由这里明写，才能被 {@code MockHttpServletResponse} 断言到。</p>
 */
public final class VideoStream {

    private static final Map<String, String> CONTENT_TYPES = Map.of(
            ".mp4", "video/mp4",
            ".m4v", "video/mp4",
            ".webm", "video/webm",
            ".mov", "video/quicktime");

    private static final String DEFAULT_TYPE = MediaType.APPLICATION_OCTET_STREAM_VALUE;

    private VideoStream() {
    }

    /**
     * 按扩展名映射 Content-Type。
     *
     * <p><b>这里不做「能不能播」的判断</b>：给 MKV 编一个 video/* 不会让它变得能播，
     * 而如实回 application/octet-stream 能让浏览器立刻失败、稳稳走降级路径。</p>
     */
    public static String contentTypeOf(String fileName) {
        if (fileName == null) {
            return DEFAULT_TYPE;
        }
        int dot = fileName.lastIndexOf('.');
        if (dot < 0) {
            return DEFAULT_TYPE;
        }
        return CONTENT_TYPES.getOrDefault(fileName.substring(dot).toLowerCase(Locale.ROOT), DEFAULT_TYPE);
    }

    /**
     * @param rangeHeader 请求里的 Range 头，没有则传 null
     * @param writeBody   false 表示这是 HEAD：响应头照给，但不写响应体
     */
    public static void write(Path file, String rangeHeader, boolean writeBody,
                             HttpServletResponse response) throws IOException {
        Resource resource = new FileSystemResource(file);
        long total = resource.contentLength();

        response.setHeader(HttpHeaders.ACCEPT_RANGES, "bytes");
        response.setContentType(contentTypeOf(file.getFileName().toString()));

        long start = 0;
        long count = total;
        int status = HttpServletResponse.SC_OK;

        if (rangeHeader != null && !rangeHeader.isBlank()) {
            ResourceRegion region = resolveRegion(resource, rangeHeader);
            if (region == null) {
                // 越界或畸形：如实回 416，并告诉对方文件到底多长
                response.setStatus(HttpServletResponse.SC_REQUESTED_RANGE_NOT_SATISFIABLE);
                response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes */" + total);
                return;
            }
            start = region.getPosition();
            count = region.getCount();
            status = HttpServletResponse.SC_PARTIAL_CONTENT;
        }

        response.setStatus(status);
        response.setContentLengthLong(count);
        if (status == HttpServletResponse.SC_PARTIAL_CONTENT) {
            response.setHeader(HttpHeaders.CONTENT_RANGE,
                    "bytes " + start + "-" + (start + count - 1) + "/" + total);
        }
        if (!writeBody || count <= 0) {
            return;
        }
        try (InputStream in = new FileInputStream(file.toFile())) {
            StreamUtils.copyRange(in, response.getOutputStream(), start, start + count - 1);
            response.getOutputStream().flush();
        }
    }

    /** 返回 null 表示这一段不存在（越界或请求头畸形） */
    private static ResourceRegion resolveRegion(Resource resource, String rangeHeader) {
        try {
            List<HttpRange> ranges = HttpRange.parseRanges(rangeHeader);
            if (ranges.isEmpty()) {
                return null;
            }
            // 浏览器只会发一段。多段（bytes=0-9,20-29）按第一段处理，不拼 multipart ——
            // 拼 multipart 是给播放器以外的下载器用的，这里没有那个调用方。
            return ranges.get(0).toResourceRegion(resource);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
