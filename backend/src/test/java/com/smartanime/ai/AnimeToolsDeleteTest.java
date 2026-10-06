package com.smartanime.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartanime.common.BizException;
import com.smartanime.dto.DownloadTaskDTO;
import com.smartanime.service.AnimeService;
import com.smartanime.service.DownloadService;
import com.smartanime.service.PlayService;
import com.smartanime.service.ResourceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 守住「模型说要删，东西就没了」这个漏洞。
 *
 * <p>这个工具最容易写错的地方是「顺手就把删除做了」—— 那正是模型越权：
 * 一句话就能把用户几十 GB 的合集连文件一起删掉，而且用户根本没机会看一眼。
 * 所以这里守的是**结论方向**：调用这个工具之后，qBittorrent 那边必须一点动静都没有，
 * 返回给模型的必须是「还没有删除」。</p>
 */
class AnimeToolsDeleteTest {

    private static final String HASH = "f8651444a2c0b3ff7e3da3cbd75da58ef5f09e19";

    private final DownloadService downloadService = mock(DownloadService.class);
    private final PendingActionService pendingActionService = new PendingActionService();
    private final AnimeTools tools = new AnimeTools(
            mock(ResourceService.class), downloadService, mock(AnimeService.class),
            mock(PlayService.class), new ObjectMapper(), pendingActionService);

    private String callDelete(boolean deleteFiles) {
        pendingActionService.beginTurn("conv-1");
        String json = tools.deleteDownload(HASH, deleteFiles);
        pendingActionService.endTurn();
        return json;
    }

    @Test
    @DisplayName("调用它绝不会真的删：qBittorrent 那边一点动静都没有")
    void neverDeletes() {
        DownloadTaskDTO task = new DownloadTaskDTO();
        task.setTorrentHash(HASH);
        task.setName("[星空字幕组] 无职转生 01-23合集");
        task.setSizeBytes(18_400_000_000L);
        when(downloadService.detail(HASH)).thenReturn(task);

        callDelete(true);

        verify(downloadService, never()).delete(any(), anyBoolean());
        verify(downloadService, never()).forget(anyString());
    }

    @Test
    @DisplayName("返回给模型的是「等待确认」，并且明说还没有删除")
    void returnsAwaitingConfirmation() {
        DownloadTaskDTO task = new DownloadTaskDTO();
        task.setTorrentHash(HASH);
        task.setName("某某合集");
        task.setSizeBytes(1024L);
        when(downloadService.detail(HASH)).thenReturn(task);

        String json = callDelete(false);

        assertThat(json).contains("awaiting_confirmation");
        assertThat(json).contains("还没有删除");
    }

    @Test
    @DisplayName("说明文案由后端从库里查出来：任务真名要出现在里面，不能只说一句「删除任务」")
    void summaryComesFromTheDatabase() {
        DownloadTaskDTO task = new DownloadTaskDTO();
        task.setTorrentHash(HASH);
        task.setName("[星空字幕组] 无职转生 01-23合集");
        task.setSizeBytes(18_400_000_000L);
        when(downloadService.detail(HASH)).thenReturn(task);

        String json = callDelete(true);

        assertThat(json).contains("无职转生 01-23合集");
        assertThat(json).contains("磁盘文件");
    }

    @Test
    @DisplayName("不删文件时说明里不能出现「删文件」这种话")
    void saysFilesAreKeptWhenNotDeleting() {
        DownloadTaskDTO task = new DownloadTaskDTO();
        task.setTorrentHash(HASH);
        task.setName("某某合集");
        when(downloadService.detail(HASH)).thenReturn(task);

        String json = callDelete(false);

        assertThat(json).contains("保留");
    }

    @Test
    @DisplayName("目标不存在时如实报错，不登记动作")
    void missingTargetIsAnError() {
        when(downloadService.detail(HASH)).thenThrow(BizException.notFound("下载任务不存在"));

        String json = callDelete(true);

        assertThat(json).contains("\"success\":false");
        assertThat(pendingActionService.listAlive("conv-1")).isEmpty();
    }
}
