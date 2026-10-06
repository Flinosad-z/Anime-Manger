package com.smartanime.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 基于 Redis 的对话记忆仓储，供 Spring AI 的 MessageWindowChatMemory 使用。
 *
 * <p>没有直接复用 Spring AI 自带的 InMemoryChatMemoryRepository，是因为规格要求会话存 Redis：
 * 后端重启后 AI 助手的历史不该丢；同时 /api/ai/history 需要能读出与模型看到的一模一样的消息序列。</p>
 *
 * <p>没有用 Jackson 的多态类型信息直接序列化 Message 对象，而是手写一层紧凑编解码：
 * Spring AI 的 Message 实现类跨版本会变（构造器、metadata 字段都可能调整），
 * 自己控制落库结构后，升级 Spring AI 也不至于让已存的会话变成无法反序列化的垃圾。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisChatMemoryRepository implements ChatMemoryRepository {

    private static final String KEY_PREFIX = "smartanime:ai:chat:";
    /** 会话保留 7 天，够用户追溯最近的对话，也不会让 Redis 无限膨胀 */
    private static final Duration TTL = Duration.ofDays(7);

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    @Override
    public List<String> findConversationIds() {
        Set<String> keys = new HashSet<>();
        ScanOptions options = ScanOptions.scanOptions().match(KEY_PREFIX + "*").count(200).build();
        try (Cursor<String> cursor = redis.scan(options)) {
            cursor.forEachRemaining(keys::add);
        } catch (Exception e) {
            // 列不出会话不影响主流程（前端通常自己保存 conversationId），降级为空列表
            log.warn("扫描 Redis 会话列表失败：{}", e.getMessage());
        }
        return keys.stream().map(k -> k.substring(KEY_PREFIX.length())).toList();
    }

    @Override
    public List<Message> findByConversationId(String conversationId) {
        try {
            String json = redis.opsForValue().get(key(conversationId));
            if (json == null || json.isBlank()) {
                return new ArrayList<>();
            }
            JsonNode root = objectMapper.readTree(json);
            List<Message> messages = new ArrayList<>();
            if (root.isArray()) {
                for (JsonNode node : root) {
                    Message message = decode(node);
                    if (message != null) {
                        messages.add(message);
                    }
                }
            }
            return messages;
        } catch (Exception e) {
            // Redis 连不上，或反序列化失败（历史结构已不兼容），都直接丢弃比让整个对话报错更合理；
            // 读取失败只降级为「无记忆」，不能让 AI 对话直接报错
            log.warn("读取会话 {} 失败，将按空历史处理：{}", conversationId, e.getMessage());
            return new ArrayList<>();
        }
    }

    @Override
    public void saveAll(String conversationId, List<Message> messages) {
        ArrayNode array = objectMapper.createArrayNode();
        for (Message message : messages) {
            ObjectNode node = encode(message);
            if (node != null) {
                array.add(node);
            }
        }
        try {
            redis.opsForValue().set(key(conversationId), objectMapper.writeValueAsString(array), TTL);
        } catch (Exception e) {
            // 记忆写入失败只降级为「无记忆」，不能让 AI 对话直接报错
            log.warn("保存会话 {} 失败：{}", conversationId, e.getMessage());
        }
    }

    @Override
    public void deleteByConversationId(String conversationId) {
        try {
            redis.delete(key(conversationId));
        } catch (Exception e) {
            // Redis 连不上时，本来也没有任何已持久化的历史可清，拒绝抛异常是忠实而非说谎；
            // 不能让「清空会话」这个按钮因为驱动层的英文连接错误而失败
            log.warn("删除会话 {} 失败，将视为已清空：{}", conversationId, e.getMessage());
        }
    }

    private String key(String conversationId) {
        return KEY_PREFIX + conversationId;
    }

    /** Message → 紧凑 JSON 节点 */
    private ObjectNode encode(Message message) {
        MessageType type = message.getMessageType();
        ObjectNode node = objectMapper.createObjectNode();
        node.put("role", type.getValue());
        node.put("text", message.getText() == null ? "" : message.getText());

        if (type == MessageType.ASSISTANT && message instanceof AssistantMessage assistant) {
            if (assistant.hasToolCalls()) {
                ArrayNode calls = node.putArray("toolCalls");
                for (AssistantMessage.ToolCall call : assistant.getToolCalls()) {
                    ObjectNode c = calls.addObject();
                    c.put("id", call.id());
                    c.put("type", call.type());
                    c.put("name", call.name());
                    c.put("arguments", call.arguments());
                }
            }
        } else if (type == MessageType.TOOL && message instanceof ToolResponseMessage tool) {
            ArrayNode responses = node.putArray("responses");
            for (ToolResponseMessage.ToolResponse r : tool.getResponses()) {
                ObjectNode n = responses.addObject();
                n.put("id", r.id());
                n.put("name", r.name());
                n.put("responseData", r.responseData());
            }
        }
        return node;
    }

    /** 紧凑 JSON 节点 → Message */
    private Message decode(JsonNode node) {
        String role = node.path("role").asText("");
        String text = node.path("text").asText("");
        MessageType type;
        try {
            type = MessageType.fromValue(role);
        } catch (Exception e) {
            return null;
        }
        return switch (type) {
            case USER -> new UserMessage(text);
            case SYSTEM -> new SystemMessage(text);
            case ASSISTANT -> {
                List<AssistantMessage.ToolCall> calls = new ArrayList<>();
                for (JsonNode c : node.path("toolCalls")) {
                    calls.add(new AssistantMessage.ToolCall(
                            c.path("id").asText(""),
                            c.path("type").asText("function"),
                            c.path("name").asText(""),
                            c.path("arguments").asText("")));
                }
                yield new AssistantMessage(text, java.util.Map.of(), calls);
            }
            case TOOL -> {
                List<ToolResponseMessage.ToolResponse> responses = new ArrayList<>();
                for (JsonNode r : node.path("responses")) {
                    responses.add(new ToolResponseMessage.ToolResponse(
                            r.path("id").asText(""),
                            r.path("name").asText(""),
                            r.path("responseData").asText("")));
                }
                yield new ToolResponseMessage(responses);
            }
        };
    }
}
