package com.smartanime.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code /api/subscriptions} 响应形状的测试。
 *
 * <p>守的是和 {@link HealthDTOTest} 同一类问题：订阅列表页按字段名取值，
 * 名字对不上就悄悄退化成兜底文案。少一个 {@code animeTitle}，
 * 列表就从「葬送的芙莉莲」变成「番剧 #1」；少一个 {@code subgroupName}，
 * 就变成误导性的「不限字幕组」—— 页面上不报任何错。</p>
 *
 * <p>契约以 {@code frontend/src/api/types.ts} 的 {@code Subscription} 为准。</p>
 */
class SubscriptionDTOTest {

    private final ObjectMapper objectMapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private JsonNode serialize() throws Exception {
        SubscriptionDTO dto = new SubscriptionDTO();
        dto.setId(1L);
        dto.setAnimeId(7L);
        dto.setAnimeTitle("葬送的芙莉莲");
        dto.setMikanBangumiId(3129);
        dto.setSubgroupId(243);
        dto.setSubgroupName("喵萌奶茶屋");
        dto.setKeyword("简日");
        dto.setResolutionPrefer("1080p");
        dto.setLanguagePrefer("简体");
        dto.setAutoDownload(true);
        dto.setEnabled(true);
        dto.setLastCheckAt(LocalDateTime.of(2026, 9, 19, 6, 0, 0));
        dto.setLastSeenHash("560c4b4e76c9cf06d941e14fc8bacc751b344bfa");
        return objectMapper.readTree(objectMapper.writeValueAsString(dto));
    }

    @Test
    @DisplayName("字段名与前端 Subscription 类型逐一对应")
    void fieldNamesMatchTheFrontendType() throws Exception {
        JsonNode root = serialize();

        List<String> keys = new ArrayList<>();
        root.fieldNames().forEachRemaining(keys::add);

        assertThat(keys).containsExactlyInAnyOrder(
                "id", "animeId", "animeTitle", "mikanBangumiId", "subgroupId", "subgroupName",
                "keyword", "resolutionPrefer", "languagePrefer", "autoDownload", "enabled",
                "lastCheckAt", "lastSeenHash");
    }

    @Test
    @DisplayName("列表页要显示的两个名字都在：番剧标题与字幕组名")
    void displayNamesArePresent() throws Exception {
        JsonNode root = serialize();

        assertThat(root.path("animeTitle").asText()).isEqualTo("葬送的芙莉莲");
        assertThat(root.path("subgroupName").asText()).isEqualTo("喵萌奶茶屋");
    }

    @Test
    @DisplayName("回归：库内列名 last_seen_infohash 不能泄漏到接口上")
    void internalColumnNameDoesNotLeak() throws Exception {
        JsonNode root = serialize();

        assertThat(root.has("lastSeenInfohash")).isFalse();
        assertThat(root.path("lastSeenHash").asText()).startsWith("560c4b4e");
    }

    @Test
    @DisplayName("字幕组解析不到时是 null，由前端自己决定怎么显示")
    void unresolvedSubgroupNameIsNull() throws Exception {
        SubscriptionDTO dto = new SubscriptionDTO();
        dto.setId(2L);
        dto.setSubgroupId(243);
        // 故意不设 subgroupName：mikan 不通时就是这个样子

        JsonNode root = objectMapper.readTree(objectMapper.writeValueAsString(dto));

        assertThat(root.path("subgroupName").isNull()).isTrue();
        assertThat(root.path("subgroupId").asInt()).isEqualTo(243);
    }
}
