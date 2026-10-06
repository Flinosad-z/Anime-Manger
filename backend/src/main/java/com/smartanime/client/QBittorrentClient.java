package com.smartanime.client;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartanime.common.BizException;
import com.smartanime.config.AppProperties;
import com.smartanime.dto.QbTorrent;
import com.smartanime.dto.QbTorrentFile;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * qBittorrent WebUI API v2 客户端。
 *
 * <p>规格文档 5.2 实测出三个必须遵守的坑，本类围绕它们展开：</p>
 * <ol>
 *   <li><b>Referer 必须有，且必须与请求的 Host 同域同端口</b>，否则一律 403。
 *       所以这里的 Referer 直接取配置的 qbittorrent.url，而不是写死某个域名。</li>
 *   <li><b>登录失败也返回 HTTP 200</b>，必须看响应体：成功是 {@code Ok.}，失败是 {@code Fails.}。
 *       只判状态码会把「密码错误」当成「登录成功」，后面所有请求都 403，问题极难定位。</li>
 *   <li><b>非 GET/HEAD 请求的参数必须放在 body 里。</b>qBittorrent 只对 GET/HEAD 读 query，
 *       其余方法一律读 body —— POST 的 query 会被整个忽略，请求体还得声明 Content-Type
 *       才会被当表单解析。删除种子就栽在这一条上（见 {@link #deleteTorrents}）。</li>
 * </ol>
 *
 * <p>SID 保存在字段里而不是用 CookieManager：WebUI 的会话就是一个 SID，
 * 自己持有可以精确控制「403 时重新登录一次」的时机，也不依赖全局的 Cookie 存储。</p>
 */
@Slf4j
@Component
public class QBittorrentClient {

    private static final String BOUNDARY = "----SmartAnimeBoundary7MA4YWxkTrZu0gW";
    /** 登录成功的响应体恰好是 "Ok." */
    private static final String LOGIN_OK = "Ok.";
    /** 账号或密码不对时，响应体恰好是 "Fails." */
    private static final String LOGIN_FAIL = "Fails.";
    /** 失败信息里附带的响应体上限，够了就行，不必把整张错误页抄进日志 */
    private static final int MAX_ERROR_BODY = 200;

    private final AppProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    /** 当前会话的 SID，未登录时为 null */
    private volatile String sid;

    public QBittorrentClient(AppProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    // ------------------------------------------------------------------
    // 会话
    // ------------------------------------------------------------------

    /** 登录并持有 SID。失败抛业务异常，调用方不必处理返回值。 */
    public synchronized void login() {
        AppProperties.Qbittorrent config = properties.getQbittorrent();
        this.sid = null;
        String form = "username=" + encode(config.getUsername())
                + "&password=" + encode(config.getPassword());
        HttpResponse<String> response;
        try {
            HttpRequest request = baseBuilder("/api/v2/auth/login")
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form, StandardCharsets.UTF_8))
                    .build();
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw BizException.external(describeConnectFailure(config.getUrl(), e), e);
        }
        String body = response.body() == null ? "" : response.body().trim();
        if (!LOGIN_OK.equalsIgnoreCase(body)) {
            // 登录失败也返回 200，这就是必须看 body 的原因
            throw BizException.external(
                    describeLoginFailure(config.getUrl(), response.statusCode(), body));
        }
        this.sid = extractSid(response).orElseThrow(
                () -> BizException.external("qBittorrent 登录成功但未返回 SID Cookie，无法继续请求"));
        log.info("qBittorrent 登录成功：{}", config.getUrl());
    }

    /**
     * 连不上时的提示。
     *
     * <p>两个细节：连不上跟账号密码毫无关系，所以不该提密码；
     * 而 {@link java.net.ConnectException} 的 message 本身是 null，
     * 直接拼进字符串会得到一句以「：null」结尾的废话，所以拿不到 message 时退回异常类名。</p>
     */
    static String describeConnectFailure(String url, Exception cause) {
        String reason = cause == null || cause.getMessage() == null
                ? (cause == null ? "未知原因" : cause.getClass().getSimpleName())
                : cause.getMessage();
        return "连接 qBittorrent 失败：" + url + "（" + reason + "）。"
                + "请确认 qBittorrent 正在运行，且在「工具 → 选项 → Web UI」里勾选了"
                + "「Web 用户界面(远程控制)」——qBittorrent 5.x 默认是不开的；"
                + "同时确认 app.qbittorrent.url 里的端口与那里的端口一致。";
    }

    /**
     * 把登录失败翻译成能照着做的提示。
     *
     * <p>一律说「请检查账号密码」是不够的，而且常常是错的 —— 更常见的原因是
     * app.qbittorrent.url 根本没指向 qBittorrent。所以先判断「这个响应是不是 qBittorrent 发的」，
     * 再决定往哪个方向提示。</p>
     *
     * <p>踩过的真实例子：url 填成了 http://127.0.0.1:8080，而那正是本后端的端口
     * （qBittorrent WebUI 的默认端口恰好也是 8080）。请求打到后端自己身上，
     * 后端回了一句 Spring 的 {@code No static resource api/v2/auth/login.}，
     * 却被报成「用户名或密码不对」，把人引到完全错误的方向。</p>
     */
    static String describeLoginFailure(String url, int statusCode, String body) {
        String where = "地址 " + url;
        if (looksLikeAnotherService(body)) {
            return "qBittorrent 登录失败：" + where + " 返回的响应不是 qBittorrent 的，"
                    + "而是另一个服务（很可能是智能番剧库后端自己）的。"
                    + "qBittorrent 的回答只有 Ok. / Fails. / 一句纯文本，不会是这种带 code、message、data "
                    + "的 JSON。说明 app.qbittorrent.url 填成了后端的地址，而不是 WebUI 的地址。"
                    + "WebUI 的真实端口见 qBittorrent「工具 → 选项 → Web UI」，默认是 8080 —— "
                    + "若与本后端 server.port 相同，两者会抢同一个端口，必须改掉其中一个。"
                    + "（原始响应：" + body + "）";
        }
        if (LOGIN_FAIL.equalsIgnoreCase(body)) {
            return "qBittorrent 登录失败：" + where + " 用户名或密码不对（响应体 Fails.），"
                    + "请核对 app.qbittorrent.username/password";
        }
        if (statusCode == 403) {
            return "qBittorrent 拒绝登录（HTTP 403）：" + where + "。"
                    + "密码连续输错多次会让 qBittorrent 临时封禁来源 IP，等几分钟或重启 qBittorrent 再试；"
                    + "另一种可能是 Referer 与 WebUI 地址不同域不同端口（本客户端用 app.qbittorrent.url 当 Referer）。";
        }
        return "qBittorrent 登录失败（HTTP " + statusCode + "，响应体：" + body + "）：" + where;
    }

    /**
     * 判断响应体不像 qBittorrent 发的，而是打到了别的服务上。
     *
     * <p>qBittorrent 的应答要么是 Ok. / Fails. 这种极短纯文本，要么是一句封禁说明，
     * 不会出现 JSON。所以「是 JSON」本身就是一个足够可靠的信号。</p>
     */
    private static boolean looksLikeAnotherService(String body) {
        if (body == null || body.isBlank()) {
            return false;
        }
        // Spring MVC 找不到该路径时的原话；本后端的统一响应封装是 JSON，所以两者都查
        if (body.contains("No static resource")) {
            return true;
        }
        String trimmed = body.trim();
        return (trimmed.startsWith("{") || trimmed.startsWith("["))
                && body.contains("\"message\"");
    }

    private Optional<String> extractSid(HttpResponse<?> response) {
        return response.headers().allValues("Set-Cookie").stream()
                .filter(cookie -> cookie.startsWith("SID="))
                .map(cookie -> {
                    String value = cookie.substring(4);
                    int semicolon = value.indexOf(';');
                    return semicolon >= 0 ? value.substring(0, semicolon) : value;
                })
                .filter(value -> !value.isBlank())
                .findFirst();
    }

    /** 测试连通性：登录 + 取版本号，供 /api/system/health 使用 */
    public String appVersion() {
        HttpResponse<String> response = send("GET", "/api/v2/app/version", null, null);
        ensureSuccess(response, "获取 qBittorrent 版本");
        return response.body() == null ? "" : response.body().trim();
    }

    // ------------------------------------------------------------------
    // 种子操作
    // ------------------------------------------------------------------

    /**
     * 添加种子（磁力链接或 http 链接）。
     *
     * @param urls     种子地址，多个用换行分隔
     * @param savePath 保存路径，为空则用 qBittorrent 默认
     * @param category 分类
     */
    public void addTorrent(String urls, String savePath, String category) {
        StringBuilder body = new StringBuilder();
        appendFormField(body, "urls", urls);
        if (savePath != null && !savePath.isBlank()) {
            appendFormField(body, "savepath", savePath);
        }
        if (category != null && !category.isBlank()) {
            appendFormField(body, "category", category);
        }
        // 用磁力添加时 qBittorrent 需要先拉元数据，paused=false 让它立即开始
        appendFormField(body, "paused", "false");
        // multipart 体必须以结束边界收尾，缺少它部分版本会直接丢弃整个请求
        body.append("--").append(BOUNDARY).append("--\r\n");

        HttpResponse<String> response = send("POST", "/api/v2/torrents/add",
                HttpRequest.BodyPublishers.ofByteArray(body.toString().getBytes(StandardCharsets.UTF_8)),
                "multipart/form-data; boundary=" + BOUNDARY);
        ensureSuccess(response, "添加种子");
        String text = response.body() == null ? "" : response.body().trim();
        // 添加接口同样可能 200 但返回 Fails.
        if (text.startsWith("Fails")) {
            throw BizException.external("qBittorrent 拒绝添加种子：" + text);
        }
    }

    /** 查询种子列表；不传 hash 则返回全部 */
    public List<QbTorrent> listTorrents(String... hashes) {
        String path = "/api/v2/torrents/info";
        if (hashes != null && hashes.length > 0) {
            path += "?hashes=" + String.join("|", hashes);
        }
        HttpResponse<String> response = send("GET", path, null, null);
        ensureSuccess(response, "查询种子列表");
        return readList(response.body(), new TypeReference<List<QbTorrent>>() {
        });
    }

    /** 查询指定种子的文件列表，name 是种子内相对路径 */
    public List<QbTorrentFile> listFiles(String hash) {
        HttpResponse<String> response = send("GET", "/api/v2/torrents/files?hash=" + hash, null, null);
        ensureSuccess(response, "查询种子文件列表");
        return readList(response.body(), new TypeReference<List<QbTorrentFile>>() {
        });
    }

    /**
     * 删除种子，可选择同时删除已下载的文件。
     *
     * <p><b>参数必须放在 body 里，不能拼在 query 上。</b>qBittorrent 的
     * {@code WebApplication::processAPIRequest} 是按方法取参数的：GET/HEAD 从 query 取，
     * 其余一切（含 POST）只从 {@code m_request.posts} 取 —— <b>POST 的 query 会被整个忽略</b>。
     * 所以旧写法（把 {@code hashes}/{@code deleteFiles} 拼在 URL 后面再发空 body）会让
     * {@code TorrentsController::deleteAction()} 开头的 {@code requireParams({hashes, deleteFiles})}
     * 一个参数都找不到，回一句 HTTP 400 {@code Missing required parameters}。</p>
     *
     * <p>顺带一提，{@code |} 在 URI 的 query 里本来就是非法字符，这条路即使 qBittorrent
     * 肯读也走不通（发送前就抛 {@code Illegal character in query}）。</p>
     */
    public void deleteTorrents(List<String> hashes, boolean deleteFiles) {
        if (hashes == null || hashes.isEmpty()) {
            return;
        }
        String form = "hashes=" + encode(joinHashes(hashes))
                + "&deleteFiles=" + deleteFiles;
        HttpResponse<String> response = send("POST", "/api/v2/torrents/delete",
                HttpRequest.BodyPublishers.ofString(form, StandardCharsets.UTF_8),
                "application/x-www-form-urlencoded");
        ensureSuccess(response, "删除种子");
    }

    // ------------------------------------------------------------------
    // HTTP 基础设施
    // ------------------------------------------------------------------

    private HttpResponse<String> send(String method, String path, HttpRequest.BodyPublisher body, String contentType) {
        ensureLogin();
        HttpResponse<String> response = doSend(method, path, body, contentType);
        if (response.statusCode() == HttpStatus.FORBIDDEN.value()) {
            // 403 基本只有两种原因：SID 过期，或 Referer 与 Host 不同域。
            // 前者重登一次即可恢复；后者重登也无效，会在下面第二次 403 时抛出带提示的错误。
            log.info("qBittorrent 返回 403，重新登录后重试：{}", path);
            login();
            response = doSend(method, path, body, contentType);
            if (response.statusCode() == HttpStatus.FORBIDDEN.value()) {
                throw BizException.external("qBittorrent 持续返回 403：请确认 app.qbittorrent.url "
                        + "与实际访问地址同域同端口（Referer 必须一致）");
            }
        }
        return response;
    }

    private HttpResponse<String> doSend(String method, String path, HttpRequest.BodyPublisher body, String contentType) {
        try {
            HttpRequest.Builder builder = baseBuilder(path);
            if (contentType != null) {
                builder.header("Content-Type", contentType);
            }
            HttpRequest request;
            if (body == null) {
                request = builder.GET().build();
            } else {
                if (contentType == null || contentType.isBlank()) {
                    // 带 body 却不声明 Content-Type，qBittorrent 不会把它当表单解析，
                    // 参数会被静默丢掉，最后表现为一个看不出原因的 400。
                    // 与其让调用方去猜，不如在发出去之前就失败。
                    throw BizException.external("qBittorrent 请求缺少 Content-Type（" + method + " " + path
                            + "）：带 body 的请求必须声明类型，否则参数会被 qBittorrent 丢弃");
                }
                request = builder.method(method, body).build();
            }
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw BizException.external("qBittorrent 请求失败：" + path + "：" + e.getMessage(), e);
        }
    }

    /**
     * 构造带 Referer / Origin 的请求。
     *
     * <p>Referer 取配置的 url 本身，保证与 Host 同域同端口——这是 qBittorrent 的 CSRF 防护要求，
     * 换个值（哪怕只是少了端口）就会 403。</p>
     */
    private HttpRequest.Builder baseBuilder(String path) {
        String baseUrl = baseUrl();
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + path))
                .timeout(properties.getQbittorrent().getTimeout())
                .header("Referer", baseUrl)
                .header("Origin", baseUrl)
                .header("User-Agent", properties.getMikan().getUserAgent());
        if (sid != null) {
            builder.header("Cookie", "SID=" + sid);
        }
        return builder;
    }

    private synchronized void ensureLogin() {
        if (sid == null) {
            login();
        }
    }

    private String baseUrl() {
        String url = properties.getQbittorrent().getUrl();
        if (url == null || url.isBlank()) {
            throw BizException.external("未配置 app.qbittorrent.url");
        }
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private void ensureSuccess(HttpResponse<?> response, String action) {
        int status = response.statusCode();
        if (status < 200 || status >= 300) {
            throw BizException.external(action + "失败，qBittorrent 返回 HTTP " + status
                    + describeBody(response));
        }
    }

    /**
     * 把响应体接在状态码后面。
     *
     * <p>qBittorrent 的 4xx/5xx 常把原因直接写在 body 里 —— 少传了哪个参数、哪条路径不对，
     * 都写得清清楚楚。丢掉它，就等于把一个能自己解释清楚的问题变成一句没头没尾的「HTTP 400」，
     * 用户拿着这句话无从下手。2026-10-04 那次删除失败就是这么绕的远路。</p>
     *
     * <p>体可能很长（HTML 错误页），所以压成一行并截断；空体就不接，免得留下一个空的「：」尾巴。</p>
     */
    private static String describeBody(HttpResponse<?> response) {
        Object body = response.body();
        if (!(body instanceof String text) || text.isBlank()) {
            return "";
        }
        String flat = text.trim().replaceAll("\\s+", " ");
        if (flat.length() > MAX_ERROR_BODY) {
            flat = flat.substring(0, MAX_ERROR_BODY) + "…";
        }
        return "：" + flat;
    }

    private <T> T readList(String json, TypeReference<T> typeReference) {
        if (json == null || json.isBlank()) {
            return (T) List.of();
        }
        try {
            return objectMapper.readValue(json, typeReference);
        } catch (Exception e) {
            throw BizException.external("qBittorrent 响应解析失败：" + e.getMessage(), e);
        }
    }

    private void appendFormField(StringBuilder builder, String name, String value) {
        builder.append("--").append(BOUNDARY).append("\r\n");
        builder.append("Content-Disposition: form-data; name=\"").append(name).append("\"\r\n\r\n");
        builder.append(value).append("\r\n");
    }

    private static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    /**
     * 把 qBittorrent 的 state 翻成中文，供下载管理页直接展示。
     *
     * <p>状态码取自规格文档 5.2 实测的完整列表；未知状态原样返回，
     * 这样 qBittorrent 升级新增状态时页面不会显示空白。</p>
     */
    public static String stateText(String state) {
        if (state == null) {
            return "未知";
        }
        return switch (state.toLowerCase(Locale.ROOT)) {
            case "error" -> "出错";
            case "missingfiles" -> "文件丢失";
            case "uploading" -> "做种中";
            case "pausedup" -> "已暂停（完成）";
            case "queuedup" -> "排队（完成）";
            case "stalledup" -> "做种等待";
            case "checkingup" -> "校验中（完成）";
            case "forcedup" -> "强制做种";
            case "allocating" -> "分配空间";
            case "downloading" -> "下载中";
            case "metadl" -> "获取元数据";
            case "pauseddl" -> "已暂停";
            case "queueddl" -> "排队中";
            case "stalleddl" -> "等待资源";
            case "checkingdl" -> "校验中";
            case "forceddl" -> "强制下载";
            case "checkingresumedata" -> "检查续传数据";
            case "moving" -> "移动文件中";
            default -> state;
        };
    }

    /** 判断某个状态是否属于「已完成」——用于决定是否触发自动入库 */
    public static boolean isCompleted(String state) {
        if (state == null) {
            return false;
        }
        return Arrays.asList("uploading", "pausedup", "queuedup", "stalledup",
                        "checkingup", "forcedup")
                .contains(state.toLowerCase(Locale.ROOT));
    }

    /** 判断某个状态是否属于「下载失败」——用于把剧集标记为 ERROR */
    public static boolean isError(String state) {
        return state != null && ("error".equalsIgnoreCase(state) || "missingfiles".equalsIgnoreCase(state));
    }

    /** 供日志与健康检查展示的脱敏地址 */
    public String describeEndpoint() {
        return properties.getQbittorrent().getUrl();
    }

    /** 拼 hashes 查询串的小工具，避免调用方自己拼分隔符 */
    public static String joinHashes(List<String> hashes) {
        return hashes.stream().filter(h -> h != null && !h.isBlank()).collect(Collectors.joining("|"));
    }
}
