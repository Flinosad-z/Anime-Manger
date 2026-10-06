package com.smartanime.service;

import com.smartanime.client.BangumiClient;
import com.smartanime.client.MikanClient;
import com.smartanime.client.PotPlayerLauncher;
import com.smartanime.client.QBittorrentClient;
import com.smartanime.config.AppProperties;
import com.smartanime.dto.HealthDTO;
import com.smartanime.dto.SystemConfigDTO;
import com.smartanime.mapper.AnimeMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * 系统级服务：依赖健康检查与配置回显。
 *
 * <p>健康检查的原则是「逐项独立、互不影响」：任何一项探测失败都不能让整个接口失败，
 * 否则 MySQL 挂掉时用户连「Redis 是好的」这个信息都看不到，
 * 而这恰恰是排查问题最需要的对照。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SystemService {

    /** 未配置 Key 时的占位值，探测时按「没配」处理 */
    private static final String PLACEHOLDER_KEY_PREFIX = "sk-please-set";

    private final AnimeMapper animeMapper;
    private final StringRedisTemplate redis;
    private final MikanClient mikanClient;
    private final QBittorrentClient qbittorrentClient;
    private final BangumiClient bangumiClient;
    private final PotPlayerLauncher potPlayerLauncher;
    private final AppProperties properties;
    private final Environment environment;

    // ------------------------------------------------------------------
    // 健康检查
    // ------------------------------------------------------------------

    /**
     * 各依赖健康状态，对应 GET /api/system/health。
     *
     * <p>顺序与前端演示数据一致，这样「演示模式」与真实后端看起来是同一张页面，
     * 便于对照排查。key 用机器名（前端据此做列表 key），name 用展示名。</p>
     */
    public HealthDTO health() {
        HealthDTO health = new HealthDTO();

        addComponent(health, "mysql", "MySQL", () -> {
            long count = animeMapper.selectCount(null);
            return Outcome.up("可用（番剧 " + count + " 部）");
        });

        addComponent(health, "redis", "Redis", () -> {
            String key = "smartanime:health:probe";
            redis.opsForValue().set(key, String.valueOf(System.currentTimeMillis()), Duration.ofMinutes(1));
            String value = redis.opsForValue().get(key);
            if (value == null) {
                throw new IllegalStateException("写入后读回为空");
            }
            return Outcome.up("可用（读写正常）");
        });

        addComponent(health, "qbittorrent", "qBittorrent",
                () -> Outcome.up("可用（版本 " + qbittorrentClient.appVersion() + "）"));

        addComponent(health, "potplayer", "PotPlayer", () -> Outcome.up(potPlayerLauncher.describe()));

        addComponent(health, "deepseek", "DeepSeek", () -> Outcome.up(probeDeepSeek()));

        addComponent(health, "mikan", "mikan", () -> {
            MikanClient.Connectivity connectivity = mikanClient.ping();
            // 主域被墙、走了备用域时算降级：功能可用，但用户的网络确实有问题
            return connectivity.usingFallback()
                    ? Outcome.degraded(connectivity.detail())
                    : Outcome.up(connectivity.detail());
        });

        addComponent(health, "bangumi", "Bangumi", () -> {
            if (!bangumiClient.isEnabled()) {
                // 主动关掉不是故障，用黄色而不是红色，否则明细里会一直挂一条误导性的错误
                return Outcome.degraded("已在配置中关闭（app.bangumi.enabled=false）");
            }
            if (!bangumiClient.ping()) {
                throw new IllegalStateException("不可达（海外服务，可配置 app.bangumi.proxy 走代理）");
            }
            return isBlank(properties.getBangumi().getProxy())
                    ? Outcome.up("可用（直连）")
                    : Outcome.up("可用（走代理）");
        });

        return health;
    }

    /**
     * 探测 DeepSeek。
     *
     * <p>用 OpenAI 兼容协议里的 {@code GET /models} 而不是发一次对话请求：
     * 前者只校验「地址可达 + Key 有效」，不消耗 token 额度，
     * 而健康检查是用户会反复点击的按钮。</p>
     */
    private String probeDeepSeek() throws Exception {
        String apiKey = environment.getProperty("spring.ai.openai.api-key", "");
        if (isBlank(apiKey) || apiKey.startsWith(PLACEHOLDER_KEY_PREFIX)) {
            throw new IllegalStateException("未配置 API Key：请设置环境变量 DEEPSEEK_API_KEY，"
                    + "或在 application-local.yml 中填写 spring.ai.openai.api-key");
        }
        String baseUrl = environment.getProperty("spring.ai.openai.base-url", "https://api.deepseek.com");
        String model = environment.getProperty("spring.ai.openai.chat.options.model", "");
        HttpResponse<String> response = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build()
                .send(HttpRequest.newBuilder()
                                .uri(URI.create(baseUrl + "/models"))
                                .timeout(Duration.ofSeconds(8))
                                .header("Authorization", "Bearer " + apiKey)
                                .GET().build(),
                        HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IllegalStateException("返回 HTTP " + response.statusCode() + "，请检查 API Key 是否正确");
        }
        return "可用（模型 " + model + "）";
    }

    /** 执行一次探测并把结果并入健康报告；探测抛异常即视为该依赖不可用 */
    private void addComponent(HealthDTO health, String key, String name, Probe probe) {
        long startedAt = System.nanoTime();
        try {
            Outcome outcome = probe.run();
            health.add(key, name,
                    outcome.degraded() ? HealthDTO.DEGRADED : HealthDTO.UP,
                    outcome.detail(),
                    elapsedMillis(startedAt));
        } catch (Exception e) {
            String detail = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            health.add(key, name, HealthDTO.DOWN, detail, elapsedMillis(startedAt));
            log.debug("健康检查项不可用：{} - {}", name, detail);
        }
    }

    /** 探测耗时。所有探测都是网络或文件系统调用，毫秒精度足够，也便于直接显示。 */
    private static long elapsedMillis(long startedAtNanos) {
        return (System.nanoTime() - startedAtNanos) / 1_000_000;
    }

    /** 成功探测的结果：说明文本 + 是否属于「能用但有降级」 */
    private record Outcome(String detail, boolean degraded) {

        static Outcome up(String detail) {
            return new Outcome(detail, false);
        }

        static Outcome degraded(String detail) {
            return new Outcome(detail, true);
        }
    }

    /** 健康探测逻辑：成功返回 {@link Outcome}，失败抛异常 */
    @FunctionalInterface
    private interface Probe {
        Outcome run() throws Exception;
    }

    // ------------------------------------------------------------------
    // 配置回显
    // ------------------------------------------------------------------

    /**
     * 配置回显，对应 GET /api/system/config。
     *
     * <p>所有密钥类字段一律打码：这个接口没有任何鉴权，
     * 原样返回等于把 qBittorrent 密码与 DeepSeek Key 暴露在本地 8080 端口上，
     * 局域网内任何设备都能直接读到。</p>
     */
    public SystemConfigDTO config() {
        SystemConfigDTO dto = new SystemConfigDTO();

        SystemConfigDTO.Mikan mikan = dto.getMikan();
        mikan.setPrimaryDomain(properties.getMikan().getPrimaryDomain());
        mikan.setFallbackDomain(properties.getMikan().getFallbackDomain());
        mikan.setProxy(properties.getMikan().getProxy());
        mikan.setRssToken(mask(properties.getMikan().getRssToken()));

        SystemConfigDTO.Qbittorrent qbittorrent = dto.getQbittorrent();
        qbittorrent.setUrl(properties.getQbittorrent().getUrl());
        qbittorrent.setUsername(properties.getQbittorrent().getUsername());
        qbittorrent.setPassword(mask(properties.getQbittorrent().getPassword()));
        qbittorrent.setCategory(properties.getQbittorrent().getCategory());
        qbittorrent.setSavePath(properties.getQbittorrent().getSavePath());

        SystemConfigDTO.Player player = dto.getPlayer();
        player.setPotplayerPath(properties.getPlayer().getPotplayerPath());
        player.setExtraArgs(properties.getPlayer().getExtraArgs());

        SystemConfigDTO.Bangumi bangumi = dto.getBangumi();
        bangumi.setEnabled(properties.getBangumi().isEnabled());
        bangumi.setTimeout(describe(properties.getBangumi().getTimeout()));
        bangumi.setProxy(properties.getBangumi().getProxy());
        bangumi.setUserAgent(properties.getBangumi().getUserAgent());

        SystemConfigDTO.Subscription subscription = dto.getSubscription();
        subscription.setEnabled(properties.getSubscription().isEnabled());
        subscription.setCron(properties.getSubscription().getCron());

        SystemConfigDTO.Ai ai = dto.getAi();
        ai.setBaseUrl(environment.getProperty("spring.ai.openai.base-url", ""));
        ai.setModel(environment.getProperty("spring.ai.openai.chat.options.model", ""));
        ai.setApiKey(mask(environment.getProperty("spring.ai.openai.api-key", "")));
        ai.setTimeout(describe(properties.getAi().getTimeout()));
        return dto;
    }

    /**
     * 把 Duration 说成配置里那种写法（{@code 30s} / {@code 2m}）。
     *
     * <p>不能直接用 {@code Duration.toString()}：那会输出 ISO-8601 的 {@code PT30S}，
     * 用户在设置页看到这个只会怀疑自己配置写错了。</p>
     */
    private static String describe(Duration duration) {
        if (duration == null) {
            return "";
        }
        long seconds = duration.toSeconds();
        if (seconds <= 0) {
            return duration.toMillis() + "ms";
        }
        if (seconds % 60 == 0) {
            return (seconds / 60) + "m";
        }
        return seconds + "s";
    }

    /**
     * 打码。
     *
     * <p>保留首 3 位与末 4 位：用户能据此确认「填的是不是我以为的那把 key」，
     * 但剩余位数不足以还原出完整凭据。</p>
     */
    static String mask(String secret) {
        if (secret == null || secret.isBlank()) {
            return "";
        }
        String value = secret.trim();
        if (value.length() <= 8) {
            return "********";
        }
        return value.substring(0, 3) + "****" + value.substring(value.length() - 4);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
