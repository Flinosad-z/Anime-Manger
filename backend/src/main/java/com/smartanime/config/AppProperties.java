package com.smartanime.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * app.* 配置绑定类，对应规格文档第 6 节的配置项清单。
 *
 * <p>用 @ConfigurationProperties 而非散落的 @Value：外部系统地址、超时、UA 这类参数
 * 条目多且会成组出现，集中绑定后既能被 IDE 提示，也方便 /api/system/config 整体回显。</p>
 */
@Data
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private Mikan mikan = new Mikan();
    private Qbittorrent qbittorrent = new Qbittorrent();
    private Player player = new Player();
    private Bangumi bangumi = new Bangumi();
    private Subscription subscription = new Subscription();
    private Ai ai = new Ai();

    /** mikan（蜜柑计划）站点参数 */
    @Data
    public static class Mikan {
        /** 主域名 */
        private String primaryDomain = "https://mikanani.me";
        /** 备用域名，主站被墙时自动降级 */
        private String fallbackDomain = "https://mikanime.tv";
        /** 伪装浏览器 UA，mikan 对默认 Java UA 有反爬 */
        private String userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                + "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
        /** 单次请求超时 */
        private Duration timeout = Duration.ofSeconds(15);
        /**
         * 代理地址，如 http://127.0.0.1:7890；留空则直连。
         *
         * <p>用 Clash 这类工具访问 mikan 时必须填：Clash 的「系统代理」只对浏览器生效，
         * Java 默认不使用系统代理，后端会直连、走被污染的系统解析器，
         * 表现成 TLS 握手失败或连接超时，而浏览器一切正常。</p>
         */
        private String proxy = "";
        /** 个人 RSS token，用于 /RSS/MyBangumi */
        private String rssToken = "";
    }

    /** qBittorrent WebUI 参数 */
    @Data
    public static class Qbittorrent {
        /**
         * WebUI 根地址。注意它同时是 Referer 的值，必须与 WebUI 实际地址同域同端口。
         *
         * <p>默认写 8081 而不是 qBittorrent 自带的 8080：本后端的 server.port 就是 8080，
         * 用默认值会让请求打到后端自己身上，报出一句和账号密码毫不相干的错。</p>
         */
        private String url = "http://127.0.0.1:8081";
        private String username = "admin";
        private String password = "adminadmin";
        /** 下载分类，便于在 qBittorrent 里区分本工具提交的任务 */
        private String category = "智能番剧库";
        /** 默认保存目录 */
        private String savePath = "D:/Anime";
        private Duration timeout = Duration.ofSeconds(10);
    }

    /** PotPlayer 播放器参数 */
    @Data
    public static class Player {
        /** 显式指定 exe 路径，留空则走注册表 / 默认路径探测 */
        private String potplayerPath = "";
        /** 追加到命令行末尾的额外参数 */
        private String extraArgs = "";
    }

    /** Bangumi 开放 API 参数（海外服务，默认允许失败降级） */
    @Data
    public static class Bangumi {
        private boolean enabled = true;
        private Duration timeout = Duration.ofSeconds(8);
        /** 代理地址，如 http://127.0.0.1:7890；国内直连 bgm.tv 会超时 */
        private String proxy = "";
        /** bgm.tv 要求带可识别 UA，否则可能被拒 */
        private String userAgent = "SmartAnimeLibrary/1.0 (https://github.com/yourname/smart-anime)";
    }

    /** 订阅追番定时任务参数 */
    @Data
    public static class Subscription {
        private boolean enabled = true;
        /** Spring cron 表达式，默认每 6 小时一轮 */
        private String cron = "0 0 */6 * * ?";
    }

    /** 大模型调用参数 */
    @Data
    public static class Ai {
        /**
         * DeepSeek 请求超时（连接 + 读取）。
         *
         * <p>Spring AI 1.0.0 的 OpenAI 自动配置**没有暴露超时配置项**，
         * 不设的话走的是 JDK HttpClient 的默认值——读取超时默认无限等待。
         * 那意味着 DeepSeek 一旦不响应，AI 筛选面板会一直转圈，
         * SSE 对话也会把连接挂到 emitter 的 5 分钟上限。所以这里显式兜底。</p>
         */
        private Duration timeout = Duration.ofSeconds(30);
    }
}
