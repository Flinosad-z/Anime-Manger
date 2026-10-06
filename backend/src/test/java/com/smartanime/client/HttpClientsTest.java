package com.smartanime.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartanime.config.AppProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;
import java.net.ProxySelector;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * 守住「按配置决定走不走代理」这件事，Mikan 与 Bangumi 共用同一份逻辑。
 *
 * <p><b>为什么需要它：</b>2026-10-04 用户报 mikan 抓不到资源（先报证书错误、后报连接超时），
 * 但同一个地址在浏览器里一切正常。真相是用户用 Clash for Windows 访问 mikan：
 * Clash 开着<b>系统代理</b>，浏览器会走它，而 <b>Java 默认不使用系统代理</b> ——
 * 后端因此直连、走被污染的系统解析器，撞上一批与该站无关的地址。
 * 项目里 Bangumi 早就配好了 {@code app.bangumi.proxy}，只有 mikan 漏了。</p>
 *
 * <p>所以这组用例守两件事：代理地址怎么解析（含几个容易写错又不容易发现的分支），
 * 以及<b>两个客户端真的把它接进了各自的 HttpClient</b> ——
 * 「逻辑写对了却没接进调用链」是这个项目反复栽跟头的地方，光测解析函数是盖不住的。</p>
 */
class HttpClientsTest {

    private static final String LABEL = "mikan";

    // ------------------------------------------------------------------
    // 代理地址怎么解析
    // ------------------------------------------------------------------

    @Test
    @DisplayName("不配代理就是直连")
    void noProxyMeansDirectConnection() {
        assertThat(HttpClients.build(Duration.ofSeconds(5), "", LABEL).proxy()).isEmpty();
        assertThat(HttpClients.build(Duration.ofSeconds(5), "   ", LABEL).proxy()).isEmpty();
        assertThat(HttpClients.build(Duration.ofSeconds(5), null, LABEL).proxy()).isEmpty();
    }

    @Test
    @DisplayName("配了代理就指向它（host 与 port 都要对）")
    void proxyIsUsedAsConfigured() {
        HttpClient client = HttpClients.build(Duration.ofSeconds(5), "http://127.0.0.1:7891", LABEL);

        assertThat(addressOf(client)).isEqualTo(new InetSocketAddress("127.0.0.1", 7891));
    }

    @Test
    @DisplayName("只写了 IP 没写端口时补 7890 —— Clash for Windows 的 mixed 端口")
    void portLessProxyFallsBackToTheClashDefault() {
        // 用户复制粘贴时最容易漏掉端口，而「漏了端口」绝不能变成「悄悄直连」
        assertThat(addressOf(HttpClients.build(Duration.ofSeconds(5), "127.0.0.1", LABEL)))
                .isEqualTo(new InetSocketAddress("127.0.0.1", 7890));
        assertThat(addressOf(HttpClients.build(Duration.ofSeconds(5), "http://127.0.0.1", LABEL)))
                .isEqualTo(new InetSocketAddress("127.0.0.1", 7890));
    }

    @Test
    @DisplayName("多写的协议头、末尾斜杠都不影响解析")
    void schemeAndTrailingSlashAreTolerated() {
        assertThat(addressOf(HttpClients.build(Duration.ofSeconds(5), "http://127.0.0.1:7890/", LABEL)))
                .isEqualTo(new InetSocketAddress("127.0.0.1", 7890));
    }

    @Test
    @DisplayName("代理值写错时退化成直连，而不是让应用起不来")
    void malformedProxyDegradesToDirectInsteadOfCrashing() {
        // 这是个启动期构造的客户端：这里抛异常等于整个后端起不来，
        // 而「代理写错」应该是能启动、能报错、能改，不该变成打不开的门
        assertThatCode(() -> HttpClients.build(Duration.ofSeconds(5), "http://[::1", LABEL))
                .doesNotThrowAnyException();

        assertThat(HttpClients.build(Duration.ofSeconds(5), "http://[::1", LABEL).proxy())
                .as("解析不了的代理值必须退回直连，绝不能一边报错一边当成配好了")
                .isEmpty();
        assertThat(HttpClients.build(Duration.ofSeconds(5), "http://", LABEL).proxy())
                .as("只写了个协议头、没有主机名，等于没配")
                .isEmpty();
    }

    @Test
    @DisplayName("连接超时如实带上（代理连通性差时靠它兜底）")
    void connectTimeoutIsCarriedThrough() {
        assertThat(HttpClients.build(Duration.ofSeconds(7), "", LABEL).connectTimeout())
                .contains(Duration.ofSeconds(7));
    }

    // ------------------------------------------------------------------
    // 接没接上：光把解析函数写对是不够的
    // ------------------------------------------------------------------

    @Test
    @DisplayName("MikanClient 真的把代理接进了自己的 HttpClient（不是只写了个没人调的方法）")
    void mikanClientActuallyUsesTheProxy() throws Exception {
        AppProperties properties = new AppProperties();
        properties.getMikan().setProxy("http://127.0.0.1:7890");

        HttpClient client = httpClientOf(new MikanClient(properties));

        assertThat(addressOf(client))
                .as("app.mikan.proxy 配了却没进 HttpClient —— 用户的 mikan 依旧会走被污染的解析器")
                .isEqualTo(new InetSocketAddress("127.0.0.1", 7890));
    }

    @Test
    @DisplayName("BangumiClient 也走同一份逻辑（抽公共工具后不能把原来的行为改坏）")
    void bangumiClientUsesTheSameLogic() throws Exception {
        AppProperties properties = new AppProperties();
        properties.getBangumi().setProxy("http://127.0.0.1:7891");

        HttpClient client = httpClientOf(new BangumiClient(properties, new ObjectMapper()));

        assertThat(addressOf(client)).isEqualTo(new InetSocketAddress("127.0.0.1", 7891));
    }

    @Test
    @DisplayName("没配代理时两个客户端都不带代理")
    void clientsStayDirectWhenNoProxyConfigured() throws Exception {
        AppProperties properties = new AppProperties();

        assertThat(httpClientOf(new MikanClient(properties)).proxy()).isEmpty();
        assertThat(httpClientOf(new BangumiClient(properties, new ObjectMapper())).proxy()).isEmpty();
    }

    // ------------------------------------------------------------------
    // 辅助
    // ------------------------------------------------------------------

    /** 取客户端里那个私有 HttpClient；业务代码不需要它，只有测试要确认代理真接进去了 */
    private static HttpClient httpClientOf(Object client) throws Exception {
        Field field = client.getClass().getDeclaredField("httpClient");
        field.setAccessible(true);
        return (HttpClient) field.get(client);
    }

    /** 从 ProxySelector 里问出一个 https 请求实际会走的代理地址 */
    private static InetSocketAddress addressOf(HttpClient client) {
        ProxySelector selector = client.proxy().orElse(null);
        assertThat(selector).as("这个 HttpClient 没有配代理").isNotNull();

        List<Proxy> proxies = selector.select(URI.create("https://mikanime.tv/RSS/Search"));
        assertThat(proxies).hasSize(1);
        assertThat(proxies.get(0).type()).isEqualTo(Proxy.Type.HTTP);
        return (InetSocketAddress) proxies.get(0).address();
    }
}
