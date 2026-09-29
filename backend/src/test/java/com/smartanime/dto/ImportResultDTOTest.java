package com.smartanime.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code POST /api/downloads/{hash}/sync} 与 {@code /classify} 响应形状的测试。
 *
 * <p>这两个接口原来返回的是 {@code DownloadTaskDTO}，而前端 {@code api/download.ts} 里
 * 声明的是 {@code { imported: number; message: string }} —— 两边都没报错：
 * {@code message} 取到 undefined 就退化成写死的「已同步到剧集表」，
 * {@code imported} 拿到的是「是否已入库」的布尔值，跟「登记了几集」完全是两回事。
 * 结果是一集都没入库，页面照样说同步成功了。</p>
 *
 * <p>那个声明不是凭空写错的：演示模式的路由确实返回 {@code { imported: 1, message: … }}，
 * 前端类型是照着演示数据写的，而真后端从来没这么答过。</p>
 *
 * <p>契约以 {@code frontend/src/api/types.ts} 的 {@code ImportResult} 为准。</p>
 */
class ImportResultDTOTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private JsonNode serialize() throws Exception {
        ImportResultDTO dto = new ImportResultDTO();
        dto.setTorrentHash("f8651444a2c0b3ff7e3da3cbd75da58ef5f09e19");
        dto.setAnimeId(1L);
        dto.setAnimeTitle("葬送的芙莉莲");
        dto.setImportedEpisodes(12);
        dto.setSkipped(false);
        dto.setMessage("已登记 12 集到《葬送的芙莉莲》。");
        return objectMapper.readTree(objectMapper.writeValueAsString(dto));
    }

    @Test
    @DisplayName("字段名与前端 ImportResult 一致")
    void fieldNamesMatchFrontendContract() throws Exception {
        JsonNode root = serialize();

        List<String> keys = new ArrayList<>();
        root.fieldNames().forEachRemaining(keys::add);
        assertThat(keys).containsExactlyInAnyOrder(
                "torrentHash", "animeId", "animeTitle", "importedEpisodes", "skipped", "message");
    }

    @Test
    @DisplayName("回归：不能有 imported 这个字段")
    void mustNotReuseImportedFieldName() throws Exception {
        JsonNode root = serialize();

        // DownloadTaskDTO 已经有一个 boolean 的 imported（是否已入库）。
        // 这里再叫 imported 就会让「布尔值」和「集数」同名不同义 —— 正是前端当初读错的那个坑。
        assertThat(root.has("imported")).isFalse();
        assertThat(root.path("importedEpisodes").isInt()).isTrue();
        assertThat(root.path("skipped").isBoolean()).isTrue();
    }

    @Test
    @DisplayName("跳过时 importedEpisodes 必须是 0，不能是 null")
    void skippedStillReportsAZeroCount() throws Exception {
        ImportResultDTO dto = new ImportResultDTO();
        dto.setTorrentHash("abc123");
        dto.setImportedEpisodes(0);
        dto.setSkipped(true);
        dto.setMessage("未关联番剧，这次没有登记任何剧集。");

        JsonNode root = objectMapper.readTree(objectMapper.writeValueAsString(dto));

        // 前端要拿它直接做数字运算/展示，null 会变成 "null 集"
        assertThat(root.path("importedEpisodes").isNull()).isFalse();
        assertThat(root.path("importedEpisodes").asInt()).isZero();
        assertThat(root.path("skipped").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("未关联番剧时 animeId 与 animeTitle 允许为空")
    void unclassifiedTaskHasNoAnimeFields() throws Exception {
        ImportResultDTO dto = new ImportResultDTO();
        dto.setTorrentHash("abc123");
        dto.setImportedEpisodes(0);
        dto.setSkipped(true);
        dto.setMessage("未关联番剧，这次没有登记任何剧集。");

        JsonNode root = objectMapper.readTree(objectMapper.writeValueAsString(dto));

        assertThat(root.path("animeId").isNull()).isTrue();
        assertThat(root.path("animeTitle").isNull()).isTrue();
    }
}
