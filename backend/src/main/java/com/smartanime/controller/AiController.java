package com.smartanime.controller;

import com.smartanime.ai.AiAssistantService;
import com.smartanime.common.R;
import com.smartanime.dto.AiChatRequest;
import com.smartanime.dto.AiFilterRequest;
import com.smartanime.dto.AiFilterResult;
import com.smartanime.dto.AiHistoryDTO;
import com.smartanime.dto.ConfirmRequest;
import com.smartanime.dto.ConfirmResultDTO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * AI 助手接口，对应规格文档 4.7。
 *
 * <p>对话接口声明 {@code text/event-stream} 的 produces，是为了让浏览器端 EventSource
 * 与 fetch 流式读取都能正确按 SSE 解析；历史与清空则仍是普通 JSON。</p>
 */
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiController {

    private final AiAssistantService aiAssistantService;

    @PostMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chat(@Valid @RequestBody AiChatRequest request) {
        return aiAssistantService.chat(request);
    }

    /**
     * 自然语言 → 筛选条件，供「发现资源」页的 AI 筛选面板使用。
     *
     * <p>不在规格文档 4.7 的原始列表里，是前端做 AI 筛选面板时补的一个端点。
     * 与 {@code /chat} 不同，它是一次性转换，不用 SSE：面板只需要一个最终结果，
     * 流式输出反而要在前端拼字符串再解析 JSON，得不偿失。</p>
     */
    @PostMapping("/filter")
    public R<AiFilterResult> filter(@Valid @RequestBody AiFilterRequest request) {
        return R.ok(aiAssistantService.parseFilter(request));
    }

    @PostMapping("/confirmations/{id}")
    public R<ConfirmResultDTO> confirm(@PathVariable String id,
                                       @Valid @RequestBody ConfirmRequest request) {
        return R.ok(aiAssistantService.confirm(id, request.isApprove()));
    }

    @GetMapping("/history/{conversationId}")
    public R<AiHistoryDTO> history(@PathVariable String conversationId) {
        return R.ok(aiAssistantService.history(conversationId));
    }

    @DeleteMapping("/history/{conversationId}")
    public R<Void> clear(@PathVariable String conversationId) {
        aiAssistantService.clearHistory(conversationId);
        return R.ok();
    }
}
