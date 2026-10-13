package com.smartanime.service;

import com.smartanime.common.PlaybackDefault;
import com.smartanime.dto.EpisodeDTO;
import com.smartanime.entity.Episode;
import com.smartanime.mapper.AnimeMapper;
import com.smartanime.mapper.EpisodeMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/**
 * 守着「外接字幕与默认播放方式是在取剧集时现算的」。
 *
 * 为什么必须现算：入库路径对已入库的任务直接返回 ALREADY_IMPORTED，
 * 若把结果写进 episode.subtitle_path，用户库里**已有的**剧集永远停在 null，
 * 功能等于对老用户没上线。
 */
class EpisodeDtoPlaybackFieldsTest {

    @TempDir
    Path dir;

    private final AnimeService service =
            new AnimeService(mock(AnimeMapper.class), mock(EpisodeMapper.class));

    private Episode episode(String fileName) {
        Episode episode = new Episode();
        episode.setId(1L);
        episode.setAnimeId(2L);
        episode.setEpisodeNo(new BigDecimal("1.0"));
        episode.setStatus("READY");
        episode.setFilePath(fileName == null ? null : dir.resolve(fileName).toString());
        return episode;
    }

    @Test
    void 有同名字幕时默认走potplayer() throws IOException {
        Files.writeString(dir.resolve("EP01.ass"), "s");
        EpisodeDTO dto = service.toEpisodeDto(episode("EP01.mkv"));

        assertNotNull(dto.getSubtitlePath(), "subtitlePath 装的应该是现算出来的发现结果");
        assertEquals(dir.resolve("EP01.ass").toString(), dto.getSubtitlePath());
        assertEquals(PlaybackDefault.POTPLAYER, dto.getPlaybackMode());
        assertEquals(PlaybackDefault.SUBTITLE_REASON, dto.getPlaybackReason());
    }

    @Test
    void 没有字幕时默认走浏览器且字幕字段为null() {
        EpisodeDTO dto = service.toEpisodeDto(episode("EP01.mkv"));

        assertNull(dto.getSubtitlePath());
        assertEquals(PlaybackDefault.BROWSER, dto.getPlaybackMode());
        assertEquals("", dto.getPlaybackReason());
    }

    @Test
    void 没有本地文件时不抛异常且默认走浏览器() {
        EpisodeDTO dto = service.toEpisodeDto(episode(null));

        assertNull(dto.getSubtitlePath());
        assertEquals(PlaybackDefault.BROWSER, dto.getPlaybackMode());
    }
}
