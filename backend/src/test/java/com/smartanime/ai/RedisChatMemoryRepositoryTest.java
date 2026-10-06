package com.smartanime.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.Message;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 守住 Redis 记忆仓储的那条设计承诺：读/写遇到 Redis 故障时降级为「无记忆」，
 * 而不是把异常冒到 Spring AI 的 ChatMemory 里、让整条 AI 对话报错。
 *
 * <p>历史教训：{@code findByConversationId} 里那句 Redis 取值曾经在 try 块之外，
 * Redis 连不上时 {@code RedisConnectionFailureException} 直接冒出去，SSE 收到
 * 「AI 助手出错：Unable to connect to Redis」，模型一次都没被调用到。</p>
 */
class RedisChatMemoryRepositoryTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final RedisChatMemoryRepository repository = new RedisChatMemoryRepository(redis, new ObjectMapper());

    @SuppressWarnings("unchecked")
    private ValueOperations<String, String> valueOps() {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        return ops;
    }

    @Test
    @DisplayName("读路径降级：Redis 连不上时返回空历史，而不是抛异常让整个对话报错")
    void readDegradesWhenRedisIsDown() {
        when(redis.opsForValue()).thenThrow(new RedisConnectionFailureException("Unable to connect to Redis"));

        List<Message> messages = repository.findByConversationId("c");

        assertThat(messages).isEmpty();
    }

    @Test
    @DisplayName("读路径降级：取值本身失败（连接在 opsForValue 之后才暴露）也要吞掉")
    void readDegradesWhenGetFails() {
        ValueOperations<String, String> ops = valueOps();
        when(ops.get(anyString())).thenThrow(new RedisConnectionFailureException("Unable to connect to Redis"));

        assertThatCode(() -> repository.findByConversationId("c")).doesNotThrowAnyException();
        assertThat(repository.findByConversationId("c")).isEmpty();
    }

    @Test
    @DisplayName("写路径式降级同源：清空历史时 Redis 连不上，不能把英文驱动错误甩给用户")
    void deleteDegradesWhenRedisIsDown() {
        doThrow(new RedisConnectionFailureException("Unable to connect to Redis"))
                .when(redis).delete(anyString());

        assertThatCode(() -> repository.deleteByConversationId("c")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("正常路径没被改坏：没有历史就是空列表")
    void readsEmptyWhenNoHistory() {
        ValueOperations<String, String> ops = valueOps();
        when(ops.get(anyString())).thenReturn(null);

        assertThat(repository.findByConversationId("c")).isEmpty();
    }

    @Test
    @DisplayName("正常路径没被改坏：一条用户消息要能原样读回来")
    void readsExistingHistory() {
        ValueOperations<String, String> ops = valueOps();
        when(ops.get(anyString())).thenReturn("[{\"role\":\"user\",\"text\":\"hi\"}]");

        List<Message> messages = repository.findByConversationId("c");

        assertThat(messages).hasSize(1);
        assertThat(messages.get(0).getText()).isEqualTo("hi");
    }
}
