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
 * {@code /api/system/health} 响应形状的测试。
 *
 * <p>为什么要守住这个形状：这个接口是「出问题时用户唯一能看到线索的地方」，
 * 而它曾经是 {@code {status, components:{mysql:{up:true,detail:"…"}}}}。
 * 前端读的是 {@code name} 与 {@code state}，字段名对不上不会抛错 ——
 * 设置页会安静地渲染出两张名叫 {@code status} 和 {@code components} 的假卡片，
 * 七个真实依赖全部消失。用户看到的是「后端没返回任何依赖状态」以外的一片正常。</p>
 *
 * <p>契约以 {@code frontend/src/api/types.ts} 里的
 * {@code SystemHealth} / {@code HealthItem} 为准。</p>
 */
class HealthDTOTest {

    /**
     * 与 Spring MVC 的 ObjectMapper 等价：注册 JavaTimeModule，并关掉
     * {@code WRITE_DATES_AS_TIMESTAMPS}。
     *
     * <p>后者不能省。裸的 {@code new ObjectMapper()} 默认把时间写成
     * {@code [2026,9,19,10,0,0]} 这样的数组，而 Spring Boot 的 Web 层会把它关掉、
     * 输出 ISO-8601 字符串。测试如果不跟着关，测的就不是线上那个 ObjectMapper，
     * 前端拿到的格式也就没人守着了。</p>
     */
    private final ObjectMapper objectMapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private JsonNode serialize() throws Exception {
        HealthDTO dto = new HealthDTO();
        dto.setCheckedAt(LocalDateTime.of(2026, 9, 19, 10, 0, 0));
        dto.add("mysql", "MySQL", HealthDTO.UP, "可用（番剧 12 部）", 3L);
        dto.add("mikan", "mikan", HealthDTO.DEGRADED, "可用（已降级到备用域名 https://mikanime.tv）", 1420L);
        dto.add("bangumi", "Bangumi", HealthDTO.DOWN, "不可达（海外服务，可配置 app.bangumi.proxy 走代理）", 8000L);
        return objectMapper.readTree(objectMapper.writeValueAsString(dto));
    }

    @Test
    @DisplayName("items 是数组，每项带前端渲染所需的全部键")
    void itemsCarryEverythingTheFrontendRenders() throws Exception {
        JsonNode first = serialize().path("items").path(0);

        List<String> keys = new ArrayList<>();
        first.fieldNames().forEachRemaining(keys::add);

        assertThat(keys).containsExactlyInAnyOrder("key", "name", "state", "detail", "latencyMs");
        assertThat(first.path("key").asText()).isEqualTo("mysql");
        assertThat(first.path("name").asText()).isEqualTo("MySQL");
        assertThat(first.path("state").asText()).isEqualTo("UP");
    }

    @Test
    @DisplayName("展示名与机器名分开：name 给人看，key 给前端做列表 key")
    void displayNameIsNotTheMachineKey() throws Exception {
        JsonNode items = serialize().path("items");

        assertThat(items).hasSize(3);
        assertThat(items.path(1).path("key").asText()).isEqualTo("mikan");
        assertThat(items.path(1).path("name").asText()).isEqualTo("mikan");
        assertThat(items.path(2).path("name").asText()).isEqualTo("Bangumi");
    }

    @Test
    @DisplayName("回归：旧的 components 映射与顶层 status 混入项不能再出现")
    void mapShapedComponentsAreGone() throws Exception {
        JsonNode root = serialize();

        // 出现过就说明有人把 DTO 改回 {名 → {up, detail}} 的老结构了
        assertThat(root.has("components")).isFalse();
        assertThat(root.path("items").path(0).has("up")).isFalse();
    }

    @Test
    @DisplayName("总体状态：有一项非 UP 就不是 UP")
    void overallStatusDegradesWhenAnyItemIsNotUp() throws Exception {
        assertThat(serialize().path("status").asText()).isEqualTo("DEGRADED");

        HealthDTO allUp = new HealthDTO();
        allUp.add("mysql", "MySQL", HealthDTO.UP, "可用", 1L);
        allUp.add("redis", "Redis", HealthDTO.UP, "可用", 1L);
        assertThat(objectMapper.readTree(objectMapper.writeValueAsString(allUp))
                .path("status").asText()).isEqualTo("UP");
    }

    @Test
    @DisplayName("mikan 走了备用域名时是 DEGRADED 而不是 UP：主域被墙要让用户看见")
    void fallbackDomainIsReportedAsDegraded() throws Exception {
        HealthDTO dto = new HealthDTO();
        dto.add("mikan", "mikan", HealthDTO.DEGRADED, "可用（已降级到备用域名 https://mikanime.tv）", 1420L);

        JsonNode item = objectMapper.readTree(objectMapper.writeValueAsString(dto)).path("items").path(0);
        assertThat(item.path("state").asText()).isEqualTo("DEGRADED");
        assertThat(item.path("detail").asText()).contains("备用域名");
        assertThat(dto.getStatus()).isEqualTo(HealthDTO.DEGRADED);
    }

    @Test
    @DisplayName("检测时间是 ISO-8601 字符串，前端 formatRelative 才认")
    void checkedAtIsIso() throws Exception {
        JsonNode checkedAt = serialize().path("checkedAt");

        // 被序列化成数组（[2026,9,19,10,0,0]）说明有人动了 ObjectMapper 的日期配置
        assertThat(checkedAt.isTextual()).isTrue();
        assertThat(checkedAt.asText()).startsWith("2026-09-19T10:00:00");
    }
}
