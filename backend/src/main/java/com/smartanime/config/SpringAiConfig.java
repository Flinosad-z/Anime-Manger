package com.smartanime.config;

import com.smartanime.ai.RedisChatMemoryRepository;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * Spring AI 相关 Bean 装配。
 *
 * <p>这里只负责装配 ChatMemory；ChatClient 的构建放在 AiAssistantService 里，
 * 因为 ChatClient 需要注入工具对象，而工具对象又反向依赖 Service 层，
 * 在配置类里成环会拖慢启动并让依赖图难以阅读。</p>
 */
@Configuration
public class SpringAiConfig {

    /**
     * 会话记忆窗口。
     *
     * <p>限制 30 条消息是因为 DeepSeek 的上下文有上限，而工具调用的中间结果体积很大；
     * 只保留最近 30 条既能维持多轮对话的连贯性，又不会让每轮请求的 token 越滚越多。</p>
     */
    @Bean
    public ChatMemory chatMemory(ChatMemoryRepository chatMemoryRepository) {
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(chatMemoryRepository)
                .maxMessages(30)
                .build();
    }

    /**
     * 给 DeepSeek 的 HTTP 客户端设置超时。
     *
     * <p><b>为什么需要这个 Bean：</b>Spring AI 1.0.0 的 OpenAI 自动配置里
     * （已核对 {@code spring-ai-autoconfigure-model-openai} 的配置元数据）**没有任何超时属性**，
     * 也没在 {@code OpenAiChatOptions} 上暴露超时字段。不干预的话走 JDK HttpClient 的默认值——
     * 读取超时是无限等待。后果是 DeepSeek 侧一旦不响应：AI 筛选面板无限转圈，
     * SSE 对话要挂满 emitter 的 5 分钟才断开，而前端两种场景都不会自己超时。</p>
     *
     * <p><b>为什么用 RestClientCustomizer 而不是别的写法：</b>自动配置是在
     * {@code OpenAiChatAutoConfiguration} 里通过 {@code ObjectProvider<RestClient.Builder>}
     * 拿到 RestClient.Builder 再交给 {@code OpenAiApi} 的，而 {@code OpenAiApi} 内部只做了
     * {@code clone()} + {@code baseUrl()}，不会覆盖 requestFactory
     * （已核对字节码）。所以往自动配置的 builder 上挂自定义器是有效且最小的改法。</p>
     *
     * <p>副作用范围可控：mikan / qBittorrent / Bangumi 三个客户端都用 JDK 的
     * {@code java.net.http.HttpClient} 并各自配了超时，不经过这个 Builder。
     * 当前全项目只有 Spring AI 的 DeepSeek 客户端消费它。</p>
     */
    @Bean
    public RestClientCustomizer deepSeekTimeoutCustomizer(AppProperties properties) {
        Duration timeout = properties.getAi().getTimeout();
        return builder -> {
            HttpClient httpClient = HttpClient.newBuilder()
                    .connectTimeout(timeout)
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();
            JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
            requestFactory.setReadTimeout(timeout);
            builder.requestFactory(requestFactory);
        };
    }
}
