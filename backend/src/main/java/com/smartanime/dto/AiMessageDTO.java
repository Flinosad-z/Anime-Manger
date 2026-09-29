package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * AI 对话历史中的一条消息。
 */
@Data
public class AiMessageDTO implements Serializable {

    /** user / assistant / system / tool */
    private String role;

    private String content;
}
