package com.smartanime.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartanime.common.BizException;
import com.smartanime.common.ErrorCode;
import com.smartanime.dto.ConfirmResultDTO;
import com.smartanime.service.DownloadService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * 守住确认端点的三条规矩：只用服务端那份参数、执行过就不能再执行、失败要能重试。
 *
 * <p>这三条各自对应一个能让删除在用户没点确认、或者用户以为没删成的情况下发生/不发生的漏洞。</p>
 */
class AiConfirmTest {

    private final DownloadService downloadService = mock(DownloadService.class);
    private final PendingActionService pendingActionService = new PendingActionService();
    private final AiAssistantService service = new AiAssistantService(
            mock(ChatClient.Builder.class), mock(ChatMemory.class), mock(AnimeTools.class),
            new ObjectMapper(), mock(FilterTextParser.class), pendingActionService, downloadService);

    /** 模拟一次工具调用登记下来的动作（参数是服务端抄的那一份） */
    private PendingAction register(String hash, boolean deleteFiles) {
        pendingActionService.beginTurn("conv-1");
        PendingAction pending = pendingActionService.register("deleteDownload",
                Map.of("torrentHash", hash, "deleteFiles", deleteFiles), "删除《某某合集》");
        pendingActionService.endTurn("conv-1");
        return pending;
    }

    @Test
    @DisplayName("确认后按服务端登记时的参数执行删除")
    void executesWithStoredParams() {
        PendingAction pending = register("abc123", true);

        ConfirmResultDTO result = service.confirm(pending.id(), true);

        assertThat(result.isSuccess()).isTrue();
        verify(downloadService).delete("abc123", true);
    }

    @Test
    @DisplayName("登记时没勾删文件，执行时就不能删文件")
    void respectsDeleteFilesFalse() {
        PendingAction pending = register("abc123", false);

        service.confirm(pending.id(), true);

        verify(downloadService).delete("abc123", false);
    }

    @Test
    @DisplayName("取消就是什么都不做")
    void cancelTouchesNothing() {
        PendingAction pending = register("abc123", true);

        ConfirmResultDTO result = service.confirm(pending.id(), false);

        assertThat(result.isSuccess()).isTrue();
        verifyNoInteractions(downloadService);
        assertThat(pendingActionService.take(pending.id())).isEmpty();
    }

    @Test
    @DisplayName("同一条确认不能重放：第二次必须报错，而且不能再删一次")
    void cannotReplay() {
        PendingAction pending = register("abc123", true);
        service.confirm(pending.id(), true);

        assertThatThrownBy(() -> service.confirm(pending.id(), true))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getErrorCode()).isEqualTo(ErrorCode.CONFLICT))
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("已删除"));
        verify(downloadService).delete(anyString(), anyBoolean());
    }

    @Test
    @DisplayName("过期或压根不存在的 id 一律报错，不能默默成功")
    void unknownIdIsRejected() {
        assertThatThrownBy(() -> service.confirm("不存在的-id", true))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getErrorCode()).isEqualTo(ErrorCode.CONFLICT))
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("已删除"));
        verifyNoInteractions(downloadService);
    }

    @Test
    @DisplayName("执行失败时动作要放回去，用户能再点一次 —— 而不是只剩一句「请让助手重做」")
    void failedExecutionKeepsTheAction() {
        PendingAction pending = register("abc123", true);
        doThrow(BizException.external("无法确认 qBittorrent 里的任务是否已删除"))
                .when(downloadService).delete("abc123", true);

        assertThatThrownBy(() -> service.confirm(pending.id(), true)).isInstanceOf(BizException.class);

        assertThat(pendingActionService.take(pending.id())).isPresent();
    }
}
