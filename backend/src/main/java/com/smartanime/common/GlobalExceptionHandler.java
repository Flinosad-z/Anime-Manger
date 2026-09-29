package com.smartanime.common;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.stream.Collectors;

/**
 * 全局异常处理器。
 *
 * <p>统一把异常折叠成 {@link R} 结构而不是让 Spring 返回默认的 Whitelabel 错误页，
 * 是为了让前端只写一套响应解析逻辑：HTTP 恒为 200，业务成败看 body.code。</p>
 *
 * <p>参数校验类异常单独处理成 400 码，方便前端把 message 直接展示给用户。</p>
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** 业务异常：预期内的失败，不需要堆栈 */
    @ExceptionHandler(BizException.class)
    public R<Void> handleBizException(BizException e, HttpServletRequest request) {
        log.warn("业务异常 [{}] {} : {}", request.getMethod(), request.getRequestURI(), e.getMessage());
        return R.fail(e.getErrorCode(), e.getMessage());
    }

    /** @Valid 校验失败（RequestBody 场景） */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public R<Void> handleMethodArgumentNotValid(MethodArgumentNotValidException e) {
        return R.fail(ErrorCode.PARAM_INVALID, collectFieldErrors(e.getBindingResult().getFieldErrors()));
    }

    /** @Valid 校验失败（表单/查询参数绑定场景） */
    @ExceptionHandler(BindException.class)
    public R<Void> handleBindException(BindException e) {
        return R.fail(ErrorCode.PARAM_INVALID, collectFieldErrors(e.getBindingResult().getFieldErrors()));
    }

    /** 缺少必填查询参数 */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public R<Void> handleMissingParam(MissingServletRequestParameterException e) {
        return R.fail(ErrorCode.PARAM_INVALID, "缺少必填参数：" + e.getParameterName());
    }

    /** 参数类型不匹配，例如 /api/animes/abc */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public R<Void> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        return R.fail(ErrorCode.PARAM_INVALID, "参数类型不正确：" + e.getName());
    }

    /** 请求体不是合法 JSON */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public R<Void> handleNotReadable(HttpMessageNotReadableException e) {
        return R.fail(ErrorCode.PARAM_INVALID, "请求体格式错误，需要合法 JSON");
    }

    /** 兜底：非预期异常要打全堆栈，方便定位 */
    @ExceptionHandler(Exception.class)
    public R<Void> handleException(Exception e, HttpServletRequest request) {
        log.error("未处理异常 [{}] {}", request.getMethod(), request.getRequestURI(), e);
        return R.fail(ErrorCode.BUSINESS_ERROR, "服务器内部错误：" + e.getMessage());
    }

    private String collectFieldErrors(java.util.List<FieldError> errors) {
        return errors.stream()
                .map(fe -> fe.getField() + " " + fe.getDefaultMessage())
                .collect(Collectors.joining("；"));
    }
}
