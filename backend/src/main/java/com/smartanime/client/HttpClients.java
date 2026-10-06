package com.smartanime.client;

import lombok.extern.slf4j.Slf4j;

import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;

/**
 * 按配置建一个「只连一个外部站点」的 {@link HttpClient}，代理相关的规则都收在这里。
 *
 * <p><b>为什么代理这件事必须由程序自己配：</b>2026-10-04 用户报 mikan 抓不到资源，
 * 但同一个地址在浏览器里正常。真相是用户用 Clash for Windows 访问 mikan ——
 * Clash 开着<b>系统代理</b>，而<b>浏览器会走系统代理，Java 默认不走</b>。
 * 于是后端直连、走本机那个被污染的系统解析器，拿到一批与该站无关的地址，
 * 表现成 TLS 握手失败或连接超时；浏览器却一直好好的。
 * 换句话说，「浏览器能打开」完全不能推出「后端也能」。</p>
 *
 * <p>配了代理之后 DNS 也不再由本机解析：走 HTTP 代理时发给代理的是域名本身
 * （{@code CONNECT mikanime.tv:443}），解析发生在代理那一端，被污染的解析器根本不参与。</p>
 *
 * <p>Clash for Windows 的 mixed 端口同时支持 HTTP 与 SOCKS，默认就是
 * {@value #DEFAULT_PROXY_PORT}，所以代理值只写 IP 不写端口时按它补全。
 * 注意这里一律按 <b>HTTP 代理</b> 使用；若你只开了 SOCKS 端口，请改填 mixed 端口。</p>
 */
@Slf4j
public final class HttpClients {

    /** 代理没写端口时用的默认值：Clash for Windows 的 mixed 端口 */
    static final int DEFAULT_PROXY_PORT = 7890;

    private HttpClients() {
    }

    /**
     * 建一个客户端。
     *
     * @param connectTimeout 连接超时
     * @param proxy          代理地址，如 {@code http://127.0.0.1:7890}；留空表示直连
     * @param siteLabel      该站点在日志里的名字，只用于把「谁在走代理」说清楚
     */
    public static HttpClient build(Duration connectTimeout, String proxy, String siteLabel) {
        HttpClient.Builder builder = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                // 跟随 302：mikan 的 /Download/ 会跳转到实际文件地址
                .followRedirects(HttpClient.Redirect.NORMAL);

        InetSocketAddress address = parseProxy(proxy, siteLabel);
        if (address != null) {
            builder.proxy(ProxySelector.of(address));
            log.info("{} 走代理：{}:{}", siteLabel, address.getHostString(), address.getPort());
        }
        return builder.build();
    }

    /**
     * 把配置里的代理值解析成地址；{@code null} 表示直连。
     *
     * <p>这个客户端是在<b>启动期</b>构造的，所以这里绝不能抛异常 ——
     * 代理值写错应该变成「能启动、日志里有话说、改了就好」，
     * 而不是一个连门都打不开的应用。任何解析不出来的值一律退回直连。</p>
     */
    static InetSocketAddress parseProxy(String proxy, String siteLabel) {
        if (proxy == null || proxy.isBlank()) {
            return null;
        }
        String configured = proxy.trim();

        URI uri;
        try {
            // 允许只写「127.0.0.1:7890」这种形式：没有协议头时补一个再解析
            uri = URI.create(configured.contains("://") ? configured : "http://" + configured);
        } catch (IllegalArgumentException e) {
            log.warn("{} 的代理地址解析不了，将直连：{}", siteLabel, configured);
            return null;
        }

        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            log.warn("{} 的代理地址里没有主机名，将直连：{}", siteLabel, configured);
            return null;
        }
        int port = uri.getPort() > 0 ? uri.getPort() : DEFAULT_PROXY_PORT;
        return new InetSocketAddress(host, port);
    }
}
