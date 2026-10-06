package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 一段对话的历史。
 *
 * <p>把「还没过期的待确认动作」一起带回来，是为了刷新页面这个场景：卡片活在内存里，
 * 一刷新就没了，而服务端那条动作还活着 —— 用户于是再没有入口去确认它。</p>
 */
@Data
public class AiHistoryDTO implements Serializable {

    private List<AiMessageDTO> messages;

    private List<PendingConfirmDTO> pendingConfirms;
}
