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
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AnimeTools tools = new AnimeTools(
            mock(ResourceService.class), downloadService, mock(AnimeService.class),
            mock(PlayService.class), objectMapper, pendingActionService);

    private String callDelete(boolean deleteFiles) {
        pendingActionService.beginTurn("conv-1");
        String json = tools.deleteDownload(HASH, deleteFiles);
        pendingActionService.endTurn("conv-1");
        return json;
    }

    /** 从工具返回的 JSON 里取出某个字段的文本（summary / note） */
    private String field(String json, String name) {
        try {
            return objectMapper.readTree(json).path(name).asText();
        } catch (Exception e) {
            throw new AssertionError("解析 deleteDownload 返回的 JSON 失败", e);
        }
    }

    /** 两段说明共享开头，取「删文件」分支在公共前缀之后的专属尾巴 */
    private static String tailAfterCommonPrefix(String longer, String shorter) {
        int i = 0;
        while (i < longer.length() && i < shorter.length()
                && longer.charAt(i) == shorter.charAt(i)) {
            i++;
        }
        return longer.substring(i);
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
        // 结论方向：note 绝不能让人觉得删除已经做完，否则「待确认」被说成了「已执行」。
        // 这里和 DownloadImportMessageTest 一个思路 —— 成功措辞不止一种写法，各查一遍。
        assertThat(field(json, "note"))
                .isNotBlank()
                .doesNotContain("已完成")
                .doesNotContain("已删除")
                .doesNotContain("删除完成");
    }

    @Test
    @DisplayName("说明文案由后端从库里查出来：任务真名要出现在里面，不能只说一句「删除任务」")
    void summaryComesFromTheDatabase() {
        DownloadTaskDTO task = new DownloadTaskDTO();
        task.setTorrentHash(HASH);
        task.setName("[星空字幕组] 无职转生 01-23合集");
        task.setSizeBytes(18_400_000_000L);
        when(downloadService.detail(HASH)).thenReturn(task);

        String withFiles = callDelete(true);
        String keepFiles = callDelete(false);

        assertThat(withFiles).contains("无职转生 01-23合集");
        // 删文件 / 不删文件是两条不同的说明；用词可以改，但两条不能变成同一条。
        assertThat(field(withFiles, "summary")).isNotEqualTo(field(keepFiles, "summary"));
    }

    @Test
    @DisplayName("不删文件时说明里不能出现「删文件」这种话")
    void saysFilesAreKeptWhenNotDeleting() {
        DownloadTaskDTO task = new DownloadTaskDTO();
        task.setTorrentHash(HASH);
        task.setName("某某合集");
        when(downloadService.detail(HASH)).thenReturn(task);

        String withFilesSummary = field(callDelete(true), "summary");
        String keepFilesSummary = field(callDelete(false), "summary");

        assertThat(keepFilesSummary).isNotEqualTo(withFilesSummary);
        // 两条说明共享「删除下载任务《真名》」开头，差异只在后面的文件去向；
        // 从「删文件」分支取出它的专属尾巴，断言「不删文件」分支里没有这句话。
        assertThat(keepFilesSummary).doesNotContain(tailAfterCommonPrefix(withFilesSummary, keepFilesSummary));
    }

    @Test
    @DisplayName("目标不存在时如实报错，不登记动作")
    void missingTargetIsAnError() {
        when(downloadService.detail(HASH)).thenThrow(BizException.notFound("下载任务不存在"));

        String json = callDelete(true);

        assertThat(json).contains("\"success\":false");
        assertThat(pendingActionService.listAlive("conv-1")).isEmpty();
    }

    @Test
    @DisplayName("这一轮已不在（闸门被还回去）时不能返回 awaiting_confirmation：不能说有卡片而卡片不存在")
    void doesNotClaimCardWhenRegistrationFails() {
        DownloadTaskDTO task = new DownloadTaskDTO();
        task.setTorrentHash(HASH);
        task.setName("某某合集");
        task.setSizeBytes(1024L);
        when(downloadService.detail(HASH)).thenReturn(task);

        // 刻意不开轮次：模拟客户端断开后闸门已还回去、工具调用迟到才到达 register。
        // 这条路上动作根本登记不进去，工具就绝不能告诉模型「等用户去点卡片」。
        String json = tools.deleteDownload(HASH, true);

        assertThat(json).doesNotContain("awaiting_confirmation");
        assertThat(field(json, "status")).isNotEqualTo("awaiting_confirmation");
        assertThat(json).contains("\"success\":false");
        // 什么也没留下：既不是孤儿动作，也没串进任何会话
        assertThat(pendingActionService.listAlive("conv-1")).isEmpty();
        assertThat(pendingActionService.listAlive("")).isEmpty();
    }
}
