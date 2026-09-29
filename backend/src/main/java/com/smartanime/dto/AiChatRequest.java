package com.smartanime.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.io.Serializable;

/**
 * AI 对话请求体，对应 POST /api/ai/chat。
 */
@Data
public class AiChatRequest implements Serializable {

    /** 会话 ID，前端生成 uuid 后固定复用；为空则后端新建一个 */
    private String conversationId;

    @NotBlank(message = "不能为空")
    private String message;
}
