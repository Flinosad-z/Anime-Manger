package com.smartanime.common;

import lombok.Getter;

/**
 * 业务异常。
 *
 * <p>Service 层抛出后由 {@link GlobalExceptionHandler} 转成统一响应体，
 * 这样 Service 不必关心 HTTP 状态码，Controller 也不必逐个 try-catch。</p>
 */
@Getter
public class BizException extends RuntimeException {

    private final ErrorCode errorCode;

    public BizException(String message) {
        this(ErrorCode.BUSINESS_ERROR, message);
    }

    public BizException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public BizException(ErrorCode errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
    }

    /** 资源不存在 */
    public static BizException notFound(String message) {
        return new BizException(ErrorCode.NOT_FOUND, message);
    }

    /** 资源状态冲突 */
    public static BizException conflict(String message) {
        return new BizException(ErrorCode.CONFLICT, message);
    }

    /** 外部系统调用失败 */
    public static BizException external(String message) {
        return new BizException(ErrorCode.EXTERNAL_ERROR, message);
    }

    /** 外部系统调用失败，保留原始异常便于日志里看到真正的原因（超时、连接被拒等） */
    public static BizException external(String message, Throwable cause) {
        return new BizException(ErrorCode.EXTERNAL_ERROR, message, cause);
    }
}
