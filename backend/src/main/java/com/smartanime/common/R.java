package com.smartanime.common;

import lombok.Data;

import java.io.Serializable;

/**
 * 统一响应体，对应规格文档 4 节的 { "code": 0, "message": "ok", "data": {} }。
 *
 * <p>用泛型而非 Map 是为了让前端能拿到编译期字段提示；code 非 0 一律视为业务错误，
 * 由 {@link GlobalExceptionHandler} 统一填充 message，避免各 Controller 各写一套错误结构。</p>
 *
 * @param <T> 业务数据类型
 */
@Data
public class R<T> implements Serializable {

    /** 业务码，0 表示成功 */
    private int code;

    /** 提示信息 */
    private String message;

    /** 业务数据 */
    private T data;

    private R(int code, String message, T data) {
        this.code = code;
        this.message = message;
        this.data = data;
    }

    public static <T> R<T> ok() {
        return new R<>(ErrorCode.SUCCESS.getCode(), "ok", null);
    }

    public static <T> R<T> ok(T data) {
        return new R<>(ErrorCode.SUCCESS.getCode(), "ok", data);
    }

    public static <T> R<T> ok(T data, String message) {
        return new R<>(ErrorCode.SUCCESS.getCode(), message, data);
    }

    public static <T> R<T> fail(String message) {
        return new R<>(ErrorCode.BUSINESS_ERROR.getCode(), message, null);
    }

    public static <T> R<T> fail(ErrorCode errorCode, String message) {
        return new R<>(errorCode.getCode(), message, null);
    }

    public boolean isSuccess() {
        return code == ErrorCode.SUCCESS.getCode();
    }
}
