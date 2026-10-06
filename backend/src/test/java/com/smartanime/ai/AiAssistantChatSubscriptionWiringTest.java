package com.smartanime.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartanime.dto.AiChatRequest;
import com.smartanime.service.DownloadService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.publisher.Flux;
import reactor.core.publisher.SignalType;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 守住 {@code chat()} 里那行真正的接线：{@code subscription.set(disposable)}。
 *
 * <p>{@link AiAssistantStreamCancelTest} 是直接调 {@code registerAbortHandlers} 的，
 * 它证明的是「给定一个订阅引用，回调会 dispose 它」—— 却从没证明 {@code chat()} 真的
 * 把 {@code subscribe(...)} 拿到的 {@code Disposable} 交了进去。把
 * {@code subscription.set(disposable);} 删掉，那条测试照样绿，而线上客户端一断开，
 * 后台流就不会被取消：工具循环照跑，{@code register} 可能在闸门已还回去之后落地，
 * 造成推不出去的孤儿卡、或把删除卡串到另一个会话。这个洞是静默的，所以在这里
 * <b>驱动真实的 {@code chat(AiChatRequest)}</b>，而不是再重建一遍接线。</p>
 *
 * <p>两条框架边界用假的：{@code ChatClient} 用 mock 的 fluent 链（真实调用不可行），
 * {@code SseEmitter} 用 {@code mockConstruction} 拦下 —— {@code chat()} 自己 new 的那个
 * emitter 被替换掉后，才能从外部拿到它注册的 {@code onError} 回调并像容器那样触发它。
 * 其余全是生产代码：{@code chat()} 的闸门、{@code registerAbortHandlers} 的共享引用、
 * {@code subscribe(...)}。断言落在可观察后果上：后台流确实被取消、轮次确实还了回去。</p>
 */
class AiAssistantChatSubscriptionWiringTest {

    private final PendingActionService pendingActionService = new PendingActionService();

    /** 用 mock 的 Builder 让 {@code initChatClient()} 把假 ChatClient 装进去（项目里既有的假客户端手法） */
    private AiAssistantService serviceWith(ChatClient chatClient) {
        ChatClient.Builder builder = mock(ChatClient.Builder.class, RETURNS_SELF);
        when(builder.build()).thenReturn(chatClient);
        AiAssistantService service = new AiAssistantService(
                builder, mock(ChatMemory.class), mock(AnimeTools.class),
                new ObjectMapper(), mock(FilterTextParser.class),
                pendingActionService, mock(DownloadService.class));
        service.initChatClient();
        return service;
    }

    /** 假 ChatClient：prompt().advisors(..).user(..).stream().chatClientResponse() 返回给定的流 */
    private ChatClient chatClientStreaming(Flux<ChatClientResponse> stream) {
        ChatClient chatClient = mock(ChatClient.class);
        ChatClient.ChatClientRequestSpec spec =
                mock(ChatClient.ChatClientRequestSpec.class, RETURNS_SELF);
        ChatClient.StreamResponseSpec streamSpec = mock(ChatClient.StreamResponseSpec.class);
        when(chatClient.prompt()).thenReturn(spec);
        when(spec.stream()).thenReturn(streamSpec);
        when(streamSpec.chatClientResponse()).thenReturn(stream);
        return chatClient;
    }

    private AiChatRequest request() {
        AiChatRequest request = new AiChatRequest();
        request.setConversationId("conv-a");
        request.setMessage("帮我把那个合集删了");
        return request;
    }

    @Test
    @DisplayName("chat() 必须把 subscribe 拿到的订阅真正交给中断处理器：客户端断开会取消后台流")
    void chatHandsSubscriptionToAbortHandler() {
        AtomicBoolean cancelled = new AtomicBoolean(false);
        // 一条永不结束、会被 dispose 的流：取消（CANCEL）时点亮 cancelled
        Flux<ChatClientResponse> stream = Flux.<ChatClientResponse>never()
                .doFinally(signal -> {
                    if (signal == SignalType.CANCEL) {
                        cancelled.set(true);
                    }
                });
        AiAssistantService service = serviceWith(chatClientStreaming(stream));

        try (MockedConstruction<SseEmitter> construction = mockConstruction(SseEmitter.class)) {
            // 走真实的 chat()：闸门、registerAbortHandlers、subscribe 全是生产代码
            SseEmitter emitter = service.chat(request());

            // 抓 chat() 自己注册上去的中断回调 —— 它内部共享的订阅引用就在这个闭包里
            ArgumentCaptor<Consumer<Throwable>> onError =
                    ArgumentCaptor.forClass(Consumer.class);
            verify(emitter).onError(onError.capture());

            // 从外部像容器那样触发「客户端断开」
            onError.getValue().accept(new RuntimeException("客户端断开"));

            assertThat(cancelled.get())
                    .as("chat() 没把 subscribe 拿到的 Disposable 交给中断处理器，"
                            + "后台流就取消不了 —— 工具循环会继续跑到 register")
                    .isTrue();
            assertThat(pendingActionService.beginTurn("conv-b"))
                    .as("中断时也必须把轮次还回去，否则闸门永久锁死")
                    .isTrue();
        }
    }
}
