package com.smartanime.common;

import lombok.Getter;

/**
 * 业务错误码。
 *
 * <p>之所以把码值集中在一个枚举里、而不是散落的魔法数字，是因为前端要按 code 做分支
 * （比如 404 弹「番剧不存在」而不是通用错误条），集中定义才能保证前后端对得上。</p>
 */
@Getter
public enum ErrorCode {

    /** 成功 */
    SUCCESS(0, "ok"),
    /** 参数校验失败 */
    PARAM_INVALID(400, "参数不合法"),
    /** 资源不存在 */
    NOT_FOUND(404, "资源不存在"),
    /** 资源状态冲突 */
    CONFLICT(409, "资源状态冲突"),
    /** 通用业务错误 */
    BUSINESS_ERROR(500, "业务处理失败"),
    /** 外部依赖不可用（mikan / qBittorrent / PotPlayer） */
    EXTERNAL_ERROR(502, "外部服务调用失败");

    private final int code;
    private final String defaultMessage;

    ErrorCode(int code, String defaultMessage) {
        this.code = code;
        this.defaultMessage = defaultMessage;
    }
}
