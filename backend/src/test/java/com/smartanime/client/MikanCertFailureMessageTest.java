package com.smartanime.client;

import com.smartanime.common.BizException;
import com.smartanime.config.AppProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.net.ssl.SSLHandshakeException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

/**
 * 守住「mikan 证书不受信任」这类失败的提示方向。
 *
 * <p>2026-10-04 用户报：发现资源报「mikan 请求异常：https://mikanime.tv/RSS/Search?…：
 * (certificate_unknown) PKIX path building failed」，但同一个地址在浏览器里能正常抓到 XML。</p>
 *
 * <p>实测的真相：本机网络在 DNS 层面把 mikan 的域名污染了。系统解析器把 {@code mikanime.tv}
 * 解析到九个与该站无关的 IP，其中一个出示的是一张自签名证书（SAN 只有 localhost / 127.0.0.1），
 * 请求它会被 302 到 m.baidu.com；而用加密 DNS（DoH）问同一个域名，拿到的是 Cloudflare 的真实地址
 * {@code 104.21.23.71}，直连它返回 200 和完整的 RSS。浏览器多半开着「安全 DNS」，绕过了被污染的
 * 解析器，所以它没事；JDK 的 HttpClient 走系统解析器，于是握手时就失败了。</p>
 *
 * <p>也就是说这**根本不是 mikan 的问题**，可原来那句「mikan 请求异常：…」加上一串
 * {@code PKIX path building failed} 的密码学内部信息，会把人引到 mikan 或程序本身上去查，
 * 而这正是本项目反复踩的「提示把人指错方向」。这组用例守的就是这句话必须指向真正的可疑对象。</p>
 *
 * <p>同时守一个反向的危险：**不能什么都往「DNS 被污染」上靠**。主域名被墙导致的超时是这个项目里
 * 已被处理的常态（见 README），那种情况说成 DNS 污染同样是在说假话，只是换了个方向而已。</p>
 */
class MikanCertFailureMessageTest {

    private static final String URL = "https://mikanime.tv/RSS/Search?searchstr=%E9%AD%94%E6%B3%95";

    /** JDK 遇到不受信证书时抛出的就是它，message 里带着 PKIX 那串 */
    private static SSLHandshakeException pkixFailure() {
        return new SSLHandshakeException(
                "PKIX path building failed: sun.security.provider.certpath.SunCertPathBuilderException: "
                        + "unable to find valid certification path to requested target");
    }

    // ------------------------------------------------------------------
    // 证书失败：必须指向本机的解析与中间人，而不是 mikan
    // ------------------------------------------------------------------

    @Test
    @DisplayName("证书不受信任时，提示要说清是证书问题，而不是「mikan 请求异常」")
    void certFailureSaysCertificateNotJustRequestFailed() {
        String message = MikanClient.describeRequestFailure(URL, pkixFailure());

        assertThat(message).contains("证书不受信任");
        // 原始那句「mikan 请求异常」给不出任何方向，正是误导的来源
        assertThat(message).doesNotContain("mikan 请求异常");
    }

    @Test
    @DisplayName("证书失败要指出真正可疑的两件事：DNS 被污染、HTTPS 中间人")
    void certFailureNamesTheRealSuspects() {
        String message = MikanClient.describeRequestFailure(URL, pkixFailure());

        assertThat(message).contains("DNS");
        assertThat(message).contains("中间人");
        // 要给出可照着做的排查动作，而不是只描述现象
        assertThat(message).contains("nslookup");
        assertThat(message).contains("223.5.5.5");
        // 用户的实际情形是用 Clash 访问 mikan，而 Java 不走系统代理 ——
        // 配置项名必须写出来，否则「网络问题」这句话对他来说没有出口
        assertThat(message).contains("app.mikan.proxy");
        assertThat(message).contains(URL);
        // 原始错误保留下来，否则排查时反而看不到证据
        assertThat(message).contains("原始错误");
    }

    @Test
    @DisplayName("证书失败要明确劝住「关掉证书校验」这条歪路")
    void certFailureWarnsAgainstDisablingVerification() {
        String message = MikanClient.describeRequestFailure(URL, pkixFailure());

        // 关掉校验确实能不再报错，但中间人劫持会静默生效 —— 必须写出来，
        // 否则「让报错消失」的诱惑会把人引到那条路上
        assertThat(message).contains("不要用");
        assertThat(message).contains("静默生效");
    }

    @Test
    @DisplayName("异常链裹了几层也要能认出来（HttpClient 常把证书错误包在别的 IOException 里）")
    void certFailureIsFoundDeepInTheCauseChain() {
        Exception wrapped = new IOException("发送请求失败",
                new IOException("SSL 层错误", pkixFailure()));

        String message = MikanClient.describeRequestFailure(URL, wrapped);

        assertThat(message).contains("证书不受信任");
    }

    // ------------------------------------------------------------------
    // 反向：别把别的失败也说成 DNS 污染
    // ------------------------------------------------------------------

    @Test
    @DisplayName("超时/连不上仍然照原样报，不能一律改口成「DNS 被污染」")
    void ordinaryFailureKeepsItsOwnStory() {
        String message = MikanClient.describeRequestFailure(URL, new ConnectException("Connection timed out"));

        // 主域名被墙导致的超时是本项目里早已处理的常态，报成 DNS 污染是换了个方向说假话
        assertThat(message).doesNotContain("证书不受信任");
        assertThat(message).doesNotContain("中间人");
        // 但原始信息必须还在，不然排查时什么都看不到
        assertThat(message).contains("Connection timed out");
        assertThat(message).contains(URL);
    }

    @Test
    @DisplayName("普通失败也要给出路：排查办法说成「若……则」，不能直接下结论")
    void ordinaryFailureStillTellsYouWhereToLook() {
        String message = MikanClient.describeRequestFailure(URL, new ConnectException("Connection timed out"));

        // 2026-10-04 用户第二次来报的就是这一条（证书错误换成了连接超时）。
        // 只把原始异常丢回去，用户拿到的仍然是一句没有出口的话
        assertThat(message).contains("app.mikan.proxy");
        assertThat(message).contains("nslookup");
        // 关键是「有条件地说」：超时既可能是这个域名真的不通，也可能是被污染到黑洞地址上，
        // 从异常本身分不出来 —— 所以只能给检查办法，一上来就断言是污染等于又把人指错方向
        assertThat(message)
                .as("普通失败的提示必须是条件句，不能直接咬定原因")
                .contains("若");
    }

    @Test
    @DisplayName("异常没有 message 时不能拼出以「：null」结尾的废话")
    void reasonlessFailureDoesNotPrintNull() {
        // ConnectException 的 message 常常就是 null，直接拼会得到一句没有信息量的废话
        String message = MikanClient.describeRequestFailure(URL, new ConnectException());

        assertThat(message).doesNotContain("null");
        assertThat(message).contains("ConnectException");
    }

    // ------------------------------------------------------------------
    // 接没接上：光把文案函数写对是不够的
    // ------------------------------------------------------------------

    @Test
    @DisplayName("证书失败真的会经由 searchByKeyword 传出来（不是只写了个没人调的方法）")
    void certFailureReachesCallersThroughTheRealSearchPath() throws Exception {
        HttpClient http = mock(HttpClient.class);
        doThrow(pkixFailure()).when(http).send(any(), any());

        MikanClient client = new MikanClient(new AppProperties(), http);

        // 两个域名都会失败，最终抛出的应当带着新文案，而不是原来那句「mikan 请求异常」
        assertThatThrownBy(() -> client.searchByKeyword("魔法"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("证书不受信任")
                .hasMessageContaining("DNS");
    }
}
