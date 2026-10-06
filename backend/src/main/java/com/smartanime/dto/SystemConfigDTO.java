package com.smartanime.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.io.Serializable;

/**
 * 系统配置回显对象，对应规格文档 4.8 的 /api/system/config。
 *
 * <p>所有密钥类字段（密码、API Key、RSS token）一律打码后返回，
 * 因为这是会被前端渲染到设置页、也可能被用户截图分享的接口，
 * 原样回显等于把凭据暴露在一个没有任何鉴权的本地 HTTP 端口上。</p>
 *
 * <p><b>结构为什么是「按系统分组 + kebab-case 键名」：</b>前端设置页的配置回显组件是通用渲染的——
 * 它按「一级分组 → 键值」两层铺开，分组名和键名分别查自己的中文标签表
 * （见 {@code frontend/src/components/settings/ConfigEcho.vue}）。
 * 也就是说这个响应的形状是**前端已经依赖的契约**，改动需要两边同步。
 * 早先这里是扁平 camelCase 字段，结果线上渲染出十几个键名原样显示的小卡片，
 * 只有离线演示模式（演示数据用的是分组形状）看起来才是对的。</p>
 *
 * <p>用嵌套静态类而不是 Map：键名写错在 Map 里只会静默渲染成错误标签，
 * 而在这里是编译错误。</p>
 */
@Data
public class SystemConfigDTO implements Serializable {

    private Mikan mikan = new Mikan();
    private Qbittorrent qbittorrent = new Qbittorrent();
    private Player player = new Player();
    private Bangumi bangumi = new Bangumi();
    private Subscription subscription = new Subscription();
    private Ai ai = new Ai();

    @Data
    public static class Mikan {
        @JsonProperty("primary-domain")
        private String primaryDomain;
        @JsonProperty("fallback-domain")
        private String fallbackDomain;
        /**
         * 代理地址，留空表示直连。
         *
         * <p>必须回显：这是「后端连不上 mikan」时唯一要查的一项，而它又是用户自己配的 ——
         * 设置页看不到它，用户就只能去翻配置文件才能确认自己填没填对。
         * 不是密钥（就是个本地地址），与 Bangumi 的 proxy 一样不打码。</p>
         */
        private String proxy;
        @JsonProperty("rss-token")
        private String rssToken;
    }

    @Data
    public static class Qbittorrent {
        private String url;
        private String username;
        private String password;
        private String category;
        @JsonProperty("save-path")
        private String savePath;
    }

    @Data
    public static class Player {
        @JsonProperty("potplayer-path")
        private String potplayerPath;
        @JsonProperty("extra-args")
        private String extraArgs;
    }

    @Data
    public static class Bangumi {
        private Boolean enabled;
        private String timeout;
        private String proxy;
        @JsonProperty("user-agent")
        private String userAgent;
    }

    @Data
    public static class Subscription {
        private Boolean enabled;
        private String cron;
    }

    @Data
    public static class Ai {
        @JsonProperty("base-url")
        private String baseUrl;
        @JsonProperty("api-key")
        private String apiKey;
        private String model;
        /** 连接与读取超时，Spring AI 自身没有这个配置项，由 app.ai.timeout 兜底 */
        private String timeout;
    }
}
