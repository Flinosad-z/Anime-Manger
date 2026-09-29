package com.smartanime;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 智能番剧库后端启动类。
 *
 * <p>串联 mikan 找资源 → qBittorrent 下载 → PotPlayer 播放 的本地工作流，
 * 并通过 Spring AI 接入 DeepSeek 提供对话式操作。</p>
 *
 * <p>开启 {@code @EnableScheduling} 是因为订阅追番依赖定时任务轮询 RSS；
 * 开启 {@code @ConfigurationPropertiesScan} 是为了让 app.* 配置类免写 @EnableConfigurationProperties。</p>
 */
@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
public class SmartAnimeApplication {

    public static void main(String[] args) {
        SpringApplication.run(SmartAnimeApplication.class, args);
    }
}
