package com.smartanime.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code GET /api/play/status} 响应形状的测试。
 *
 * <p>这个接口曾经复用 {@code PlayResultDTO}，于是返回的是 {@code success}，
 * 而前端 {@code PlayStatus} 读的是 {@code available}。两边都不报错，
 * 只是设置页永远显示「未检测到 PotPlayer」，哪怕 PotPlayer 装得好好的。</p>
 *
 * <p>契约以 {@code frontend/src/api/types.ts} 的 {@code PlayStatus} 为准。</p>
 */
class PlayStatusDTOTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("可用性字段叫 available，不是 success")
    void availabilityIsCalledAvailable() throws Exception {
        PlayStatusDTO dto = new PlayStatusDTO();
        dto.setAvailable(true);
        dto.setPlayerPath("C:\\Program Files\\DAUM\\PotPlayer\\PotPlayerMini64.exe");
        dto.setMessage("可用");

        JsonNode root = objectMapper.readTree(objectMapper.writeValueAsString(dto));

        List<String> keys = new ArrayList<>();
        root.fieldNames().forEachRemaining(keys::add);
        assertThat(keys).containsExactlyInAnyOrder("available", "playerPath", "message");

        // 回归：这是播放结果对象的字段名，不该出现在可用性响应里
        assertThat(root.has("success")).isFalse();
        assertThat(root.path("available").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("available 是布尔值，不是字符串：前端按真值判断")
    void availableIsBoolean() throws Exception {
        PlayStatusDTO dto = new PlayStatusDTO();
        dto.setAvailable(false);
        dto.setMessage("未找到 PotPlayer");

        JsonNode root = objectMapper.readTree(objectMapper.writeValueAsString(dto));

        assertThat(root.path("available").isBoolean()).isTrue();
        assertThat(root.path("available").asBoolean()).isFalse();
        assertThat(root.path("playerPath").isNull()).isTrue();
    }
}
