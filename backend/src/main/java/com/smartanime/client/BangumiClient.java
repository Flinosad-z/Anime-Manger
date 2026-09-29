package com.smartanime.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartanime.config.AppProperties;
import com.smartanime.dto.BangumiEpisode;
import com.smartanime.dto.BangumiSubject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Bangumi（bgm.tv）客户端 —— 可选增强，允许整体失败。
 *
 * <p>规格文档 5.3 明确指出 api.bgm.tv 与封面 CDN 都是海外服务，国内直连会超时，
 * 因此这里所有方法都遵守同一条铁律：<b>不抛异常、只记日志、返回空值</b>。
 * 番剧库的主流程（mikan + qBittorrent）绝不能因为一个第三方元数据服务挂掉而失败。</p>
 *
 * <p>超时默认 8 秒，而不是沿用 mikan 的 15 秒：这个调用是「锦上添花」，
 * 让用户为了一个封面多等 15 秒是不可接受的。</p>
 */
@Slf4j
@Component
public class BangumiClient {

    private static final String BASE_URL = "https://api.bgm.tv";

    private final AppProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public BangumiClient(AppProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = buildHttpClient(properties.getBangumi());
    }

    /** 代理是启动期一次性读取的：运行中改代理需要重启，这个取舍换来了每条请求都不用重复建连 */
    private HttpClient buildHttpClient(AppProperties.Bangumi config) {
        HttpClient.Builder builder = HttpClient.newBuilder()
                .connectTimeout(config.getTimeout())
                .followRedirects(HttpClient.Redirect.NORMAL);
        String proxy = config.getProxy();
        if (proxy != null && !proxy.isBlank()) {
            try {
                URI uri = URI.create(proxy.trim());
                int port = uri.getPort() > 0 ? uri.getPort() : 7890;
                builder.proxy(ProxySelector.of(new InetSocketAddress(uri.getHost(), port)));
                log.info("Bangumi 走代理：{}:{}", uri.getHost(), port);
            } catch (Exception e) {
                log.warn("app.bangumi.proxy 解析失败，将直连：{}", proxy);
            }
        }
        return builder.build();
    }

    /** 条目详情；失败返回 empty */
    public Optional<BangumiSubject> getSubject(int subjectId) {
        if (!isEnabled()) {
            return Optional.empty();
        }
        return tryGet("/v0/subjects/" + subjectId, BangumiSubject.class);
    }

    /** 关键词搜索动画条目；失败返回空列表 */
    public List<BangumiSubject> searchSubjects(String keyword) {
        if (!isEnabled() || keyword == null || keyword.isBlank()) {
            return List.of();
        }
        try {
            String body = "{\"keyword\":" + objectMapper.writeValueAsString(keyword.trim())
                    + ",\"filter\":{\"type\":[2]}}";
            HttpResponse<String> response = httpClient.send(
                    requestBuilder("/v0/search/subjects")
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                            .build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                log.warn("Bangumi 搜索返回 HTTP {}，降级为空结果", response.statusCode());
                return List.of();
            }
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode data = root.path("data");
            List<BangumiSubject> subjects = new ArrayList<>();
            if (data.isArray()) {
                for (JsonNode node : data) {
                    subjects.add(objectMapper.treeToValue(node, BangumiSubject.class));
                }
            }
            return subjects;
        } catch (Exception e) {
            // 网络不可达、超时、证书问题都在这里被吞掉，只留一行日志
            log.warn("Bangumi 搜索失败（已降级）：{}", e.getMessage());
            return List.of();
        }
    }

    /** 剧集列表；失败返回空列表 */
    public List<BangumiEpisode> getEpisodes(int subjectId) {
        if (!isEnabled()) {
            return List.of();
        }
        try {
            HttpResponse<String> response = httpClient.send(
                    requestBuilder("/v0/episodes?subject_id=" + subjectId + "&type=0")
                            .GET().build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                log.warn("Bangumi 剧集列表返回 HTTP {}，降级为空结果", response.statusCode());
                return List.of();
            }
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode data = root.path("data");
            List<BangumiEpisode> episodes = new ArrayList<>();
            if (data.isArray()) {
                for (JsonNode node : data) {
                    episodes.add(objectMapper.treeToValue(node, BangumiEpisode.class));
                }
            }
            return episodes;
        } catch (Exception e) {
            log.warn("Bangumi 剧集列表失败（已降级）：{}", e.getMessage());
            return List.of();
        }
    }

    /** 连通性探测，供 /api/system/health 使用；同样不抛异常 */
    public boolean ping() {
        if (!isEnabled()) {
            return false;
        }
        try {
            HttpResponse<String> response = httpClient.send(
                    requestBuilder("/v0/subjects?limit=1").GET().build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return response.statusCode() == 200;
        } catch (Exception e) {
            log.debug("Bangumi 探测失败：{}", e.getMessage());
            return false;
        }
    }

    public boolean isEnabled() {
        return properties.getBangumi().isEnabled();
    }

    private <T> Optional<T> tryGet(String path, Class<T> type) {
        try {
            HttpResponse<String> response = httpClient.send(
                    requestBuilder(path).GET().build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                log.warn("Bangumi {} 返回 HTTP {}，降级使用 mikan 元数据", path, response.statusCode());
                return Optional.empty();
            }
            return Optional.ofNullable(objectMapper.readValue(response.body(), type));
        } catch (Exception e) {
            log.warn("Bangumi {} 调用失败（已降级）：{}", path, e.getMessage());
            return Optional.empty();
        }
    }

    private HttpRequest.Builder requestBuilder(String path) {
        return HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + path))
                .timeout(properties.getBangumi().getTimeout())
                // bgm.tv 明确要求带可识别的 UA，缺省 Java UA 可能被直接拒绝
                .header("User-Agent", properties.getBangumi().getUserAgent())
                .header("Accept", "application/json");
    }
}
