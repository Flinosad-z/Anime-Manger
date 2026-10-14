package com.smartanime.service;

import com.smartanime.common.PlaybackDefault;
import com.smartanime.dto.EpisodeDTO;
import com.smartanime.entity.Episode;
import com.smartanime.mapper.AnimeMapper;
import com.smartanime.mapper.EpisodeMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 守着「外接字幕与默认播放方式是在取剧集时现算的」。
 *
 * 为什么必须现算：入库路径对已入库的任务直接返回 ALREADY_IMPORTED，
 * 若把结果写进 episode.subtitle_path，用户库里**已有的**剧集永远停在 null，
 * 功能等于对老用户没上线。
 *
 * <p>三个 auto 档的用例故意不给 {@code playPreferenceService} 打桩：Mockito 对 String 返回 null，
 * 而 null 按规格归一化成 auto —— 也就是这个开关出现之前的行为。要测另外两档的用例自己打桩。</p>
 */
class EpisodeDtoPlaybackFieldsTest {

    @TempDir
    Path dir;

    private final PlayPreferenceService playPreferenceService = mock(PlayPreferenceService.class);

    private final AnimeService service =
            new AnimeService(mock(AnimeMapper.class), mock(EpisodeMapper.class), playPreferenceService);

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

    @Test
    void 偏好浏览器时有字幕的集也走浏览器且说清字幕不会显示() throws IOException {
        when(playPreferenceService.current()).thenReturn(PlaybackDefault.BROWSER);
        Files.writeString(dir.resolve("EP01.ass"), "s");

        EpisodeDTO dto = service.toEpisodeDto(episode("EP01.mkv"));

        assertNotNull(dto.getSubtitlePath(), "字幕还是照找 —— 偏好只改默认指向，不改发现结果");
        assertEquals(PlaybackDefault.BROWSER, dto.getPlaybackMode());
        assertEquals(PlaybackDefault.FORCED_BROWSER_REASON, dto.getPlaybackReason());
    }

    @Test
    void 偏好potplayer时没字幕的集也走potplayer() {
        when(playPreferenceService.current()).thenReturn(PlaybackDefault.POTPLAYER);

        EpisodeDTO dto = service.toEpisodeDto(episode("EP01.mkv"));

        assertNull(dto.getSubtitlePath());
        assertEquals(PlaybackDefault.POTPLAYER, dto.getPlaybackMode());
        assertEquals("", dto.getPlaybackReason());
    }
}
