package com.smartanime.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartanime.service.DownloadService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.SignalType;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * 守住「客户端断开 / SSE 超时时，后台那条响应式流真的被取消」。
 *
 * <p>不取消的话：闸门在这里就还回去了，而工具循环跑在一条与 HTTP 请求无关的响应式链上、
 * 照常跑完，随时可能 {@code register} —— 动作要么变成推不出去的孤儿卡（刷新也查不到，
 * 10 分钟后静默过期，而模型刚告诉用户「界面上有卡片」），要么串到另一个会话的页面上。
 * 这是本特性「确认不串台」保证里的一个真洞，且是静默的：真链路的 e2e 抓不住它
 * （假客户端不会真的断开），所以在这里把两条中断路径的回调从外部驱动一遍。</p>
 */
class AiAssistantStreamCancelTest {

    private final PendingActionService pendingActionService = new PendingActionService();
    private final AiAssistantService service = new AiAssistantService(
            mock(ChatClient.Builder.class), mock(ChatMemory.class), mock(AnimeTools.class),
            new ObjectMapper(), mock(FilterTextParser.class), pendingActionService,
            mock(DownloadService.class));

    /** 订阅一条永不结束的流，返回的句柄被 dispose 时会点亮 cancelled */
    private Disposable neverEndingStream(AtomicBoolean cancelled) {
        return Flux.<Object>never()
                .doFinally(signal -> {
                    if (signal == SignalType.CANCEL) {
                        cancelled.set(true);
                    }
                })
                .subscribe();
    }

    /** 能抓到 onTimeout / onError 回调的 SseEmitter：单测里造不出真连接，就自己驱动这两个回调 */
    private static final class CapturingEmitter extends SseEmitter {
        Runnable timeoutHandler;
        Consumer<Throwable> errorHandler;
        int completeCount;

        @Override
        public void onTimeout(Runnable callback) {
            this.timeoutHandler = callback;
        }

        @Override
        public void onError(Consumer<Throwable> callback) {
            this.errorHandler = callback;
        }

        @Override
        public void complete() {
            this.completeCount++;
            super.complete();
        }
    }

    @Test
    @DisplayName("客户端断开：取消后台流，并把轮次还回去")
    void clientDisconnectCancelsStream() {
        CapturingEmitter emitter = new CapturingEmitter();
        AtomicBoolean cancelled = new AtomicBoolean(false);
        AtomicReference<Disposable> subscription = new AtomicReference<>(neverEndingStream(cancelled));

        pendingActionService.beginTurn("conv-a");
        service.registerAbortHandlers(emitter, "conv-a", subscription);

        emitter.errorHandler.accept(new IllegalStateException("客户端断开"));

        assertThat(cancelled.get()).as("后台流必须被取消，否则工具循环会继续跑到 register").isTrue();
        // 闸门还回去了：下一轮能被接进来
        assertThat(pendingActionService.beginTurn("conv-b")).isTrue();
    }

    @Test
    @DisplayName("SSE 超时：取消后台流、还回轮次、收尾连接（只 complete 一次）")
    void timeoutCancelsStream() {
        CapturingEmitter emitter = new CapturingEmitter();
        AtomicBoolean cancelled = new AtomicBoolean(false);
        AtomicReference<Disposable> subscription = new AtomicReference<>(neverEndingStream(cancelled));

        pendingActionService.beginTurn("conv-a");
        service.registerAbortHandlers(emitter, "conv-a", subscription);

        emitter.timeoutHandler.run();

        assertThat(cancelled.get()).as("后台流必须被取消").isTrue();
        assertThat(pendingActionService.beginTurn("conv-b")).isTrue();
        assertThat(emitter.completeCount).isEqualTo(1);
    }

    @Test
    @DisplayName("还没 subscribe 就断了也不能出事：不 NPE，闸门照样还回去")
    void abortBeforeSubscribeIsSafe() {
        CapturingEmitter emitter = new CapturingEmitter();
        AtomicReference<Disposable> subscription = new AtomicReference<>();

        pendingActionService.beginTurn("conv-a");
        service.registerAbortHandlers(emitter, "conv-a", subscription);

        emitter.errorHandler.accept(new IllegalStateException("连接还没建立就断了"));

        assertThat(pendingActionService.beginTurn("conv-b")).isTrue();
    }
}
