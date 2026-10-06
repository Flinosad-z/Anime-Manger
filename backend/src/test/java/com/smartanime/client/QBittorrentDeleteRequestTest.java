package com.smartanime.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartanime.common.BizException;
import com.smartanime.config.AppProperties;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * 守住「删除任务」真的能把参数送到 qBittorrent 手上。
 *
 * <p><b>2026-10-04 用户报的故障：</b>点删除得到
 * 「从 qBittorrent 删除任务失败：…qBittorrent 返回 HTTP 400」。任务还在，本地记录也留着了。</p>
 *
 * <p><b>根因（已对着 qBittorrent 源码三层核实）：</b>旧代码把 {@code hashes} 与
 * {@code deleteFiles} 拼在 <b>URL 的 query</b> 上，同时发一个空 body、也不带 Content-Type 的 POST。
 * 而 qBittorrent 的 {@code WebApplication::processAPIRequest} 取参数是按方法分的 ——</p>
 *
 * <pre>
 * if ((method == GET) || (method == HEAD)) { 从 query 取 }
 * else                                     { params = m_request.posts; }   // POST 完全不看 query
 * </pre>
 *
 * <p>于是 {@code TorrentsController::deleteAction()} 开头的
 * {@code requireParams({hashes, deleteFiles})} 一个参数都找不到，抛 {@code APIError(BadParams)}；
 * 同一个文件把 {@code BadParams} 映射成 {@code BadRequestHTTPError} —— 就是那个 HTTP 400。
 * 响应体里其实写着原话 {@code Missing required parameters: hashes, deleteFiles}，
 * 但 {@code ensureSuccess} 把 body 丢掉了，所以用户只看到一句没有出路的「HTTP 400」。</p>
 *
 * <p>这也解释了为什么五个调用点里只有删除坏：登录是 POST+urlencoded body、加种子是
 * POST+multipart body、查列表与查文件是 GET+query，<b>只有删除是「POST 却把参数放在 query」</b>。</p>
 *
 * <p><b>这个假 qBittorrent 为什么值得存在：</b>它不是「照着我以为的样子」造的桩，
 * 它照着上面那条<b>真实的参数归属规则</b>办事 —— GET 只认 query、POST 只认 body（且必须是
 * urlencoded，与 qBittorrent 的 HTTP 解析器一致）。正因为它会像真货那样把 query 上的参数
 * 视而不见，旧代码打上来才会 400。如果桩子偷懒把两边合并着读，这个 bug 就永远测不出来。</p>
 */
class QBittorrentDeleteRequestTest {

    private static final String HASH = "31d00f3ae0bb7367fc72a54ed81dfaca9c20af31";
    private static final String HASH_2 = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";

    /** qBittorrent 缺参数时回的原话，来自 APIController::requireParams */
    private static final String MISSING_PARAMS_BODY = "Missing required parameters: hashes, deleteFiles";

    private HttpServer server;
    private String baseUrl;
    private final List<Recorded> recorded = new ArrayList<>();

    /** 未单独处理的路径一律按失败回应，方便测「失败信息里有没有带上 body」 */
    private int defaultFailureStatus = 500;
    private String defaultFailureBody = "";

    /** 一次被观测到的请求，用于断言「我们到底发了什么」 */
    private record Recorded(String method, String path, String query, String contentType, String body) {
    }

    @BeforeEach
    void startFakeQbittorrent() throws IOException {
        // 端口给 0 让系统分配，避免和本机真的 qBittorrent（或别的测试）抢端口
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v2/", this::handle);
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stopFakeQbittorrent() {
        if (server != null) {
            server.stop(0);
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String query = exchange.getRequestURI().getQuery();
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        recorded.add(new Recorded(exchange.getRequestMethod(), path, query, contentType, body));

        if (path.equals("/api/v2/auth/login")) {
            exchange.getResponseHeaders().add("Set-Cookie", "SID=fake-sid; path=/");
            respond(exchange, 200, "Ok.");
            return;
        }

        if (path.equals("/api/v2/torrents/delete")) {
            Map<String, String> params = paramsOf(exchange.getRequestMethod(), query, contentType, body);
            if (!params.containsKey("hashes") || !params.containsKey("deleteFiles")) {
                // 这就是真 qBittorrent 干的事：缺参数 → BadParams → 400，并把缺了哪些说出来
                respond(exchange, 400, MISSING_PARAMS_BODY);
                return;
            }
            respond(exchange, 200, "");
            return;
        }

        // 其余路径（app/version 等）按可配置的失败回应，供下面那组用例使用
        respond(exchange, defaultFailureStatus, defaultFailureBody);
    }

    /**
     * 照 qBittorrent 的规则取参数：GET/HEAD 只认 query，其余只认 body。
     *
     * <p>body 只在 Content-Type 是 form-urlencoded 时才解析 —— 这一条同样是照着
     * qBittorrent 的 HTTP 解析器来的，它不会把一段没有声明类型的 body 当成表单
     * （这也正是那个 4.3.8 的著名 issue #15754 的另一面）。</p>
     */
    private static Map<String, String> paramsOf(String method, String query, String contentType, String body) {
        String source = null;
        if ("GET".equals(method) || "HEAD".equals(method)) {
            source = query;
        } else if (contentType != null && contentType.startsWith("application/x-www-form-urlencoded")) {
            source = body;
        }
        return parseForm(source);
    }

    private static Map<String, String> parseForm(String form) {
        Map<String, String> result = new LinkedHashMap<>();
        if (form == null || form.isBlank()) {
            return result;
        }
        for (String pair : form.split("&")) {
            int eq = pair.indexOf('=');
            if (eq < 0) {
                continue;
            }
            result.put(decode(pair.substring(0, eq)), decode(pair.substring(eq + 1)));
        }
        return result;
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        }
    }

    private QBittorrentClient client() {
        AppProperties properties = new AppProperties();
        properties.getQbittorrent().setUrl(baseUrl);
        return new QBittorrentClient(properties, new ObjectMapper());
    }

    private Recorded lastDeleteRequest() {
        return recorded.stream()
                .filter(r -> r.path().equals("/api/v2/torrents/delete"))
                .reduce((first, second) -> second)
                .orElseThrow(() -> new AssertionError("根本没有发出删除请求"));
    }

    // ------------------------------------------------------------------
    // 参数必须走 body
    // ------------------------------------------------------------------

    @Test
    @DisplayName("删除请求必须能成功——参数放在 query 上会被 qBittorrent 当成没传")
    void deleteTorrentsActuallyReachesQbittorrent() {
        assertThatCode(() -> client().deleteTorrents(List.of(HASH), true))
                .as("参数若放在 query 上，qBittorrent 会看不到，回 400「Missing required parameters」")
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("参数真的以表单形式发在 body 上，不是拼在 URL 后面")
    void paramsTravelInTheBodyNotTheQueryString() {
        client().deleteTorrents(List.of(HASH), true);
        Recorded request = lastDeleteRequest();

        assertThat(request.method()).isEqualTo("POST");
        // 关键的一行：qBittorrent 对 POST 只看 body，所以 query 里绝不能是参数的落脚点
        assertThat(request.query())
                .as("POST 的参数放在 query 上等于没传，这正是 2026-10-04 那次 HTTP 400 的根因")
                .isNull();
        assertThat(request.contentType())
                .as("没有声明 form-urlencoded 的 body，qBittorrent 不会把它当表单解析")
                .isNotNull()
                .startsWith("application/x-www-form-urlencoded");

        Map<String, String> sent = parseForm(request.body());
        assertThat(sent).containsEntry("hashes", HASH);
        assertThat(sent).containsEntry("deleteFiles", "true");
    }

    @Test
    @DisplayName("deleteFiles 传 false 时也必须显式发出去——它是 qBittorrent 的必填项")
    void deleteFilesIsAlwaysSentEvenWhenFalse() {
        client().deleteTorrents(List.of(HASH), false);

        Map<String, String> sent = parseForm(lastDeleteRequest().body());
        // 少发这个参数同样会 400（requireParams 要求它存在）。
        // 以后有人觉得「false 就不必发了」，这条用例会拦住
        assertThat(sent).containsEntry("deleteFiles", "false");
    }

    @Test
    @DisplayName("多个哈希用竖线连接，qBittorrent 按竖线拆开")
    void multipleHashesArePipeSeparated() {
        client().deleteTorrents(List.of(HASH, HASH_2), true);

        String hashes = parseForm(lastDeleteRequest().body()).get("hashes");
        // qBittorrent 侧是 params()["hashes"].split('|')，分隔符只能是竖线
        assertThat(hashes).isEqualTo(HASH + "|" + HASH_2);
    }

    @Test
    @DisplayName("空列表不发请求——没有东西要删时不该打扰 qBittorrent")
    void emptyHashListSendsNothing() {
        client().deleteTorrents(List.of(), true);

        assertThat(recorded).isEmpty();
    }

    // ------------------------------------------------------------------
    // 失败信息必须带上 qBittorrent 的原话
    // ------------------------------------------------------------------

    @Test
    @DisplayName("HTTP 失败时要把 qBittorrent 的响应体带出来，不能只报一个状态码")
    void failureMessageCarriesTheResponseBody() {
        defaultFailureStatus = 400;
        defaultFailureBody = MISSING_PARAMS_BODY;

        // 2026-10-04 那次排查之所以绕了远路，就是因为只看到一句「HTTP 400」，
        // 而 qBittorrent 当时回的 body 里明明白白写着缺了哪些参数
        assertThatThrownBy(() -> client().appVersion())
                .isInstanceOf(BizException.class)
                .hasMessageContaining("HTTP 400")
                .hasMessageContaining("Missing required parameters");
    }

    @Test
    @DisplayName("响应体为空时不留下一个空的「：」尾巴")
    void emptyBodyLeavesNoDanglingColon() {
        defaultFailureStatus = 500;
        defaultFailureBody = "";

        // 空 body 时若照拼成「HTTP 500：」，读起来像是话被截断了
        assertThatThrownBy(() -> client().appVersion())
                .isInstanceOf(BizException.class)
                .hasMessageContaining("HTTP 500")
                .hasMessageNotContaining("：null")
                .withFailMessage("失败信息不能以「：」收尾")
                .satisfies(e -> assertThat(e.getMessage()).doesNotEndWith("："));
    }

    // ------------------------------------------------------------------
    // 防重犯的约束
    // ------------------------------------------------------------------

    @Test
    @DisplayName("带 body 却不声明 Content-Type 的请求，在发出去之前就失败")
    void bodyWithoutContentTypeFailsFast() throws Exception {
        QBittorrentClient client = client();
        Method doSend = QBittorrentClient.class.getDeclaredMethod(
                "doSend", String.class, String.class, HttpRequest.BodyPublisher.class, String.class);
        doSend.setAccessible(true);

        // 这条守的是一个「今天还轮不到它上场」的约束：眼下每个带 body 的调用点
        // （登录、加种子、删除）都声明了 Content-Type，所以它一次也不会响。
        // 但一旦将来有人漏了，qBittorrent 会静默丢掉参数、只回一个看不出原因的 400 ——
        // 正是这次踩的坑。所以宁可在这里就失败，也别让它跑到线上再说。
        Throwable thrown = catchThrowable(() -> doSend.invoke(client, "POST",
                "/api/v2/torrents/delete", HttpRequest.BodyPublishers.ofString("hashes=abc"), null));

        assertThat(thrown).isInstanceOf(InvocationTargetException.class);
        assertThat(thrown.getCause())
                .isInstanceOf(BizException.class)
                .hasMessageContaining("Content-Type");
        assertThat(recorded).as("这种请求根本不该发出去").isEmpty();
    }
}
