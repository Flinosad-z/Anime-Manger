package com.smartanime.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartanime.service.DownloadService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * 守住「待确认动作真的会被推到前端」以及「推过了不重复推」。
 *
 * <p>这件事坏掉的表现很隐蔽：模型照常回一句「请在界面上确认」，而卡片永远不会出现，
 * 用户以为自己在等一个不存在的按钮 —— 服务端那条待确认动作 10 分钟后静默过期，
 * 界面上什么也看不出来。</p>
 */
class AiAssistantConfirmEventTest {

    private final PendingActionService pendingActionService = new PendingActionService();
    private final AiAssistantService service = new AiAssistantService(
            mock(ChatClient.Builder.class), mock(ChatMemory.class), mock(AnimeTools.class),
            new ObjectMapper(), mock(FilterTextParser.class), pendingActionService,
            mock(DownloadService.class));

    private List<Map<String, Object>> drain(String conversationId) {
        List<Map<String, Object>> events = new ArrayList<>();
        service.emitPendingConfirmations(conversationId, events::add);
        return events;
    }

    @Test
    @DisplayName("推出来的事件带 id、动作名和说明，类型是 confirm")
    void pushesConfirmEvents() {
        pendingActionService.beginTurn("conv-1");
        PendingAction pending = pendingActionService.register("deleteDownload",
                Map.of("torrentHash", "abc"), "删除下载任务《某某合集》");
        pendingActionService.endTurn("conv-1");

        List<Map<String, Object>> events = drain("conv-1");

        assertThat(events).hasSize(1);
        assertThat(events.get(0))
                .containsEntry("type", "confirm")
                .containsEntry("id", pending.id())
                .containsEntry("action", "deleteDownload")
                .containsEntry("summary", "删除下载任务《某某合集》");
    }

    @Test
    @DisplayName("同一个动作只推一次，下一轮不会再冒出来一张重复的卡片")
    void doesNotRepeat() {
        pendingActionService.beginTurn("conv-1");
        pendingActionService.register("deleteDownload", Map.of("torrentHash", "abc"), "…");
        pendingActionService.endTurn("conv-1");

        assertThat(drain("conv-1")).hasSize(1);
        assertThat(drain("conv-1")).isEmpty();
    }

    @Test
    @DisplayName("别的会话的动作不会被推到这个会话里")
    void doesNotLeakAcrossConversations() {
        pendingActionService.beginTurn("conv-other");
        pendingActionService.register("deleteDownload", Map.of("torrentHash", "abc"), "…");
        pendingActionService.endTurn("conv-other");

        assertThat(drain("conv-1")).isEmpty();
    }
}
