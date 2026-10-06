package com.smartanime.ai;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 守住待确认动作的四条性质：取出即失效、取消后不能执行、过期取不出来、只列自己会话的。
 *
 * <p>这些性质是「模型无论怎么胡说都删不掉东西」这句话的全部依据 —— 它们每一条都对应
 * 一个能让删除在用户没点确认的情况下发生的漏洞。</p>
 */
class PendingActionServiceTest {

    private static final String CONV = "conv-1";

    private final PendingActionService service = new PendingActionService();

    private PendingAction register(String conversationId) {
        service.beginTurn(conversationId);
        PendingAction pending = service.register("deleteDownload",
                Map.of("torrentHash", "abc", "deleteFiles", true), "删除《X》");
        service.endTurn(conversationId);
        return pending;
    }

    @Test
    @DisplayName("登记的动作带着登记时那份参数，能原样取出来")
    void registerThenTake() {
        PendingAction pending = register(CONV);

        PendingAction taken = service.take(pending.id()).orElseThrow();

        assertThat(taken.action()).isEqualTo("deleteDownload");
        assertThat(taken.params())
                .containsEntry("torrentHash", "abc")
                .containsEntry("deleteFiles", true);
        assertThat(taken.summary()).isEqualTo("删除《X》");
        assertThat(taken.conversationId()).isEqualTo(CONV);
    }

    @Test
    @DisplayName("取过一次就没了：同一条确认不能重放")
    void takeIsOneShot() {
        PendingAction pending = register(CONV);

        assertThat(service.take(pending.id())).isPresent();
        assertThat(service.take(pending.id())).isEmpty();
    }

    @Test
    @DisplayName("取消之后取不出来（用户点了取消，这件事就不该还能被执行）")
    void discardMakesItGone() {
        PendingAction pending = register(CONV);

        service.discard(pending.id());

        assertThat(service.take(pending.id())).isEmpty();
    }

    @Test
    @DisplayName("执行失败后放回去，用户能再点一次")
    void restoreBringsItBack() {
        PendingAction pending = register(CONV);
        PendingAction taken = service.take(pending.id()).orElseThrow();

        service.restore(taken);

        assertThat(service.take(pending.id())).isPresent();
    }

    @Test
    @DisplayName("过期的动作取不出来，也不出现在会话的存活列表里")
    void expiredIsGone() {
        // 等 10 分钟不是测试该干的事，把 TTL 拨成负数，造一个「登记时就已过期」的动作
        service.ttl = Duration.ofMillis(-1);
        PendingAction pending = register(CONV);

        assertThat(service.take(pending.id())).isEmpty();
        assertThat(service.listAlive(CONV)).isEmpty();
    }

    @Test
    @DisplayName("只列自己会话的动作，别把另一个标签页的删掉请求摆到这边来")
    void listAliveIsPerConversation() {
        register("conv-other");
        PendingAction mine = register(CONV);

        assertThat(service.listAlive(CONV)).extracting(PendingAction::id).containsExactly(mine.id());
    }

    @Test
    @DisplayName("推过一次的动作不再重复推，但还留在存活列表里（刷新页面要能看到）")
    void takeUnannouncedOnlyOnce() {
        PendingAction pending = register(CONV);

        assertThat(service.takeUnannounced(CONV)).extracting(PendingAction::id).containsExactly(pending.id());
        assertThat(service.takeUnannounced(CONV)).isEmpty();
        assertThat(service.listAlive(CONV)).extracting(PendingAction::id).containsExactly(pending.id());
    }

    @Test
    @DisplayName("同一时刻只放一轮对话进来，第二轮要被挡掉")
    void onlyOneTurnAtATime() {
        assertThat(service.beginTurn(CONV)).isTrue();
        assertThat(service.beginTurn("conv-2")).isFalse();

        service.endTurn(CONV);

        assertThat(service.beginTurn("conv-2")).isTrue();
    }

    @Test
    @DisplayName("已过期的轮次不能再释放闸门：迟到的收尾不会抹掉新轮次的持有权")
    void staleTurnDoesNotReleaseGate() {
        assertThat(service.beginTurn("conv-1")).isTrue();
        service.endTurn("conv-1");
        assertThat(service.beginTurn("conv-2")).isTrue();

        // conv-1 早已结束，它的收尾迟到又调了一次 endTurn，不该把 conv-2 的闸门抹掉
        service.endTurn("conv-1");

        assertThat(service.beginTurn("conv-3")).isFalse();
    }

    @Test
    @DisplayName("没有轮次在跑时拒绝登记：不能造一个推不出去的孤儿动作")
    void registerWithoutTurnReturnsNothing() {
        // 客户端断开后闸门被还回去、工具调用迟到，就会走到这里。
        // 登记一个 conversationId="" 的孤儿动作等于让模型对用户谎称「界面上有一张卡片」，
        // 所以这里必须什么都登记不了，由调用方去如实回话。
        PendingAction orphan = service.register("deleteDownload", Map.of("torrentHash", "abc"), "…");

        assertThat(orphan).isNull();
        assertThat(service.takeUnannounced(CONV)).isEmpty();
        assertThat(service.listAlive("")).isEmpty();
    }
}
