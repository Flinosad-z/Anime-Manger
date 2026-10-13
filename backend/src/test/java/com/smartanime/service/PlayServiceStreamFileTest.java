package com.smartanime.service;

import com.smartanime.client.PotPlayerLauncher;
import com.smartanime.common.BizException;
import com.smartanime.entity.Episode;
import com.smartanime.mapper.PlayHistoryMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 守着「流式口子只读已入库的文件」。
 *
 * 规格 4.5：同样的能力挂在 episodeId 上，能读的是「已入库的文件」；
 * 挂在路径参数上，能读的是整块磁盘 —— 所以这个方法是那个边界的唯一实现处。
 */
class PlayServiceStreamFileTest {

    @TempDir
    Path dir;

    private final EpisodeService episodeService = mock(EpisodeService.class);
    private final PlayService playService =
            new PlayService(mock(PotPlayerLauncher.class), episodeService, mock(PlayHistoryMapper.class));

    private void given(Episode episode) {
        when(episodeService.getOrThrow(1L)).thenReturn(episode);
    }

    @Test
    void 文件在磁盘上时返回它的路径() throws IOException {
        Path file = dir.resolve("EP01.mp4");
        Files.writeString(file, "x");
        Episode episode = new Episode();
        episode.setFilePath(file.toString());
        given(episode);

        assertEquals(file, playService.resolveEpisodeFile(1L));
    }

    @Test
    void 没登记过文件时如实报错() {
        Episode episode = new Episode();
        episode.setFilePath(null);
        given(episode);

        BizException ex = assertThrows(BizException.class, () -> playService.resolveEpisodeFile(1L));
        assertTrue(ex.getMessage().contains("还没有本地文件"), ex.getMessage());
    }

    @Test
    void 文件不在了时如实报错而不是回一个不存在的路径() {
        Episode episode = new Episode();
        episode.setFilePath(dir.resolve("已经删掉了.mp4").toString());
        given(episode);

        BizException ex = assertThrows(BizException.class, () -> playService.resolveEpisodeFile(1L));
        assertTrue(ex.getMessage().contains("不在磁盘上"), ex.getMessage());
    }
}
