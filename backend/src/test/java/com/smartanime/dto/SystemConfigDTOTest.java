package com.smartanime.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code /api/system/config} 响应形状的测试。
 *
 * <p>为什么值得单独测一个 DTO：前端设置页的配置回显是**通用渲染**的——
 * 它按「一级分组 → 键值」两层铺开，分组名和键名各自查一张中文标签表。
 * 后端一旦把结构改成扁平的（比如 `aiBaseUrl` 而不是 `ai.base-url`），
 * 前端不会报错，只会安静地渲染出一堆键名原样显示的小卡片。
 * 这类「不报错的错误」正是最需要测试守住的。</p>
 *
 * <p>本测试只做序列化，不启动 Spring 容器。</p>
 */
class SystemConfigDTOTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private JsonNode serialize() throws Exception {
        SystemConfigDTO dto = new SystemConfigDTO();
        dto.getMikan().setPrimaryDomain("https://mikanani.me");
        dto.getMikan().setFallbackDomain("https://mikanime.tv");
        dto.getMikan().setProxy("http://127.0.0.1:7890");
        dto.getQbittorrent().setSavePath("D:/Anime");
        dto.getPlayer().setPotplayerPath("");
        dto.getBangumi().setTimeout("8s");
        dto.getAi().setBaseUrl("https://api.deepseek.com");
        dto.getAi().setModel("deepseek-flash");
        dto.getAi().setApiKey("sk-abc****wxyz");
        dto.getAi().setTimeout("30s");
        return objectMapper.readTree(objectMapper.writeValueAsString(dto));
    }

    @Test
    @DisplayName("最外层按系统分组，前端才能查到中文分组名")
    void groupsAreTopLevelKeys() throws Exception {
        JsonNode root = serialize();

        List<String> groups = new ArrayList<>();
        root.fieldNames().forEachRemaining(groups::add);

        assertThat(groups).containsExactlyInAnyOrder(
                "mikan", "qbittorrent", "player", "bangumi", "subscription", "ai");
    }

    @Test
    @DisplayName("组内键名是 kebab-case，与前端标签表的键一致")
    void innerKeysAreKebabCase() throws Exception {
        JsonNode root = serialize();

        assertThat(root.path("mikan").path("primary-domain").asText()).isEqualTo("https://mikanani.me");
        assertThat(root.path("mikan").path("fallback-domain").asText()).isEqualTo("https://mikanime.tv");
        assertThat(root.path("qbittorrent").path("save-path").asText()).isEqualTo("D:/Anime");
        assertThat(root.path("player").path("potplayer-path").asText()).isEmpty();
        assertThat(root.path("ai").path("base-url").asText()).isEqualTo("https://api.deepseek.com");
        assertThat(root.path("ai").path("api-key").asText()).isEqualTo("sk-abc****wxyz");
    }

    @Test
    @DisplayName("回归：扁平的 camelCase 字段不能再出现在响应里")
    void flatCamelCaseKeysAreGone() throws Exception {
        JsonNode root = serialize();

        // 这些是改造前的形状，出现过就说明有人把 DTO 改回扁平结构了
        assertThat(root.has("mikanPrimaryDomain")).isFalse();
        assertThat(root.has("aiBaseUrl")).isFalse();
        assertThat(root.has("qbittorrentSavePath")).isFalse();
        assertThat(root.path("qbittorrent").has("savePath")).isFalse();
        assertThat(root.path("ai").has("baseUrl")).isFalse();
    }

    @Test
    @DisplayName("超时字段被回显，用户在设置页能确认 app.ai.timeout 生效了")
    void timeoutFieldsAreExposed() throws Exception {
        JsonNode root = serialize();

        assertThat(root.path("bangumi").path("timeout").asText()).isEqualTo("8s");
        assertThat(root.path("ai").path("timeout").asText()).isEqualTo("30s");
    }

    @Test
    @DisplayName("mikan 的代理也被回显，用户不必去翻配置文件才能确认自己填没填")
    void mikanProxyIsExposed() throws Exception {
        JsonNode root = serialize();

        // 2026-10-04：后端连不上 mikan 而浏览器正常，根因是 Java 不使用系统代理，
        // 唯一的修法是用户自己往 app.mikan.proxy 里填代理地址。
        // 这正是「配了没配、填对没填对」最需要被看到的时候，设置页却看不到它的话，
        // 用户只能去翻 application-local.yml —— 而那个文件本来就是他最容易搞错的地方
        assertThat(root.path("mikan").path("proxy").asText()).isEqualTo("http://127.0.0.1:7890");
        // 与 Bangumi 保持一致：代理就是个本地地址，不是密钥，不打码
        assertThat(root.path("bangumi").has("proxy")).isTrue();
    }
}
