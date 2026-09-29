package com.smartanime.client;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 守住 qBittorrent 登录失败的提示方向。
 *
 * <p>这类「提示把人指错方向」的问题和字段名错配是同一类：程序不报错，
 * 只是给出一个错误结论，然后人就照着错误结论去折腾。这里守的就是
 * 「url 指错地址」时绝不能报成「用户名或密码不对」。</p>
 */
class QBittorrentLoginMessageTest {

    private static final String URL = "http://127.0.0.1:8080";

    /** 用户实际遇到的响应体：请求打到后端自己身上，Spring 返回的 500 */
    private static final String BACKEND_ENVELOPE =
            "{\"code\":500,\"message\":\"服务器内部错误：No static resource api/v2/auth/login.\","
                    + "\"data\":null,\"success\":false}";

    @Test
    void foreignServiceResponseMustNotBlameCredentials() {
        String message = QBittorrentClient.describeLoginFailure(URL, 200, BACKEND_ENVELOPE);

        // 关键：不能把矛头指向账号密码，那正是当初误导人的地方
        assertThat(message).doesNotContain("用户名或密码不对");
        // 要指向真正的排查方向：地址填错，以及端口冲突
        assertThat(message).contains("app.qbittorrent.url");
        assertThat(message).contains("server.port");
        assertThat(message).contains("Web UI");
    }

    @Test
    void bareSpringMessageIsAlsoRecognised() {
        // 有的部署关掉了统一异常封装，body 可能只留 Spring 的原话
        String message = QBittorrentClient.describeLoginFailure(URL, 404, "No static resource api/v2/auth/login.");
        assertThat(message).doesNotContain("用户名或密码不对");
        assertThat(message).contains("app.qbittorrent.url");
    }

    @Test
    void failsBodyMeansCredentials() {
        String message = QBittorrentClient.describeLoginFailure(URL, 200, "Fails.");
        assertThat(message).contains("用户名或密码");
        assertThat(message).contains("Fails.");
    }

    @Test
    void forbiddenMentionsBanAndReferer() {
        String message = QBittorrentClient.describeLoginFailure(URL, 403,
                "Your IP address has been banned after too many failed authentication attempts.");
        assertThat(message).contains("403");
        assertThat(message).contains("封禁");
        // 403 的另一大成因是 Referer 不同域不同端口，提示里要带上
        assertThat(message).contains("Referer");
    }

    @Test
    void unknownResponseIsEchoedBack() {
        String message = QBittorrentClient.describeLoginFailure(URL, 502, "Bad Gateway");
        assertThat(message).contains("502");
        assertThat(message).contains("Bad Gateway");
        assertThat(message).contains(URL);
    }

    @Test
    void blankBodyIsNotMistakenForForeignService() {
        String message = QBittorrentClient.describeLoginFailure(URL, 200, "");
        assertThat(message).doesNotContain("不是 qBittorrent 的");
        assertThat(message).contains("HTTP 200");
    }

    // ------------------------------------------------------------------
    // 连不上时的提示（走的是另一个分支，不经过登录）
    // ------------------------------------------------------------------

    @Test
    void connectFailureDoesNotPrintNullReason() {
        // ConnectException 的 message 本身就是 null，直接拼会得到以「：null」结尾的废话
        String message = QBittorrentClient.describeConnectFailure(
                "http://127.0.0.1:8081", new java.net.ConnectException());

        assertThat(message).doesNotContain("null");
        // 拿不到 message 时要退回异常类名，至少让人知道是哪类错
        assertThat(message).contains("ConnectException");
        assertThat(message).contains("http://127.0.0.1:8081");
    }

    @Test
    void connectFailurePointsToWebUiSwitchNotPassword() {
        String message = QBittorrentClient.describeConnectFailure(
                "http://127.0.0.1:8081", new java.net.ConnectException("Connection refused"));

        // 连不上跟密码没有关系，提示里不该出现密码
        assertThat(message).doesNotContain("密码");
        // qBittorrent 5.x 默认不开 WebUI，这是连不上的头号原因，必须写进提示
        assertThat(message).contains("Web 用户界面");
        assertThat(message).contains("Connection refused");
    }

    @Test
    void connectFailureSurvivesNullCause() {
        String message = QBittorrentClient.describeConnectFailure(URL, null);
        assertThat(message).contains("未知原因");
        assertThat(message).doesNotContain("null");
    }
}
