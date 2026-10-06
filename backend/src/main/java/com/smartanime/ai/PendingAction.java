package com.smartanime.ai;

import java.util.Map;

/**
 * 一个「等用户在界面上点确认」的破坏性动作。
 *
 * <p>参数在登记时由服务端抄一份存下来，执行时只看这一份 —— 请求里再带什么都不作数。
 * 否则用户点的是「确认删除《A》」那张卡，真正被删掉的却可能是别的东西。</p>
 */
public record PendingAction(
        String id,
        String conversationId,
        String action,
        Map<String, Object> params,
        String summary,
        long expiresAt) {
}
