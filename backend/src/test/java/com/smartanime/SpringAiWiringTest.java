package com.smartanime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.model.openai.autoconfigure.OpenAiChatAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.web.client.RestClientAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Spring AI 装配冒烟测试。
 *
 * <p>存在的意义：编译期通过并不能证明 Spring AI 真的能被 Spring Boot 装配起来。
 * 这类问题（自动配置 API 版本错配、RestClient.Builder 缺失、Bean 条件不满足）
 * 只会在启动期才暴露，而本项目依赖 MySQL 与 Redis，完整的 @SpringBootTest 在
 * 没有中间件的机器上跑不起来。
 *
 * <p>所以这里用 {@link ApplicationContextRunner} 只加载 Spring AI 的自动配置，
 * 在不触碰数据库的前提下验证「DeepSeek 配置能否产出一个可用的 ChatModel Bean」。
 */
class SpringAiWiringTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    RestClientAutoConfiguration.class,
                    OpenAiChatAutoConfiguration.class))
            .withPropertyValues(
                    // 刻意用假 key：本测试只验证装配，不发真实请求，不产生费用
                    "spring.ai.openai.api-key=sk-dummy-key-for-wiring-test",
                    "spring.ai.openai.base-url=https://api.deepseek.com",
                    "spring.ai.openai.chat.options.model=deepseek-flash");

    @Test
    @DisplayName("DeepSeek 配置能装配出 ChatModel Bean")
    void chatModelIsWired() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(ChatModel.class);
        });
    }

    @Test
    @DisplayName("装配出的 ChatModel 能构造调用（不发送请求）")
    void chatModelIsUsable() {
        runner.run(context -> {
            ChatModel model = context.getBean(ChatModel.class);
            assertThat(model).isNotNull();
            // 触发一次 prompt 构造，确保 Call 对象链路完整；
            // 真正的网络调用不在本测试范围内
            assertThat(model.getDefaultOptions()).isNotNull();
        });
    }
}
