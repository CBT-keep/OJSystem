package com.oj.server.common;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/**
 * 全局异常处理器
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * 处理业务异常
     * @param ex 业务异常
     * @return ApiResponse<Void>
     */
    @ExceptionHandler(BizException.class)
    public ResponseEntity<ApiResponse<Void>> handleBizException(BizException ex) {
        ErrorCode errorCode = ex.getErrorCode();
        return ResponseEntity.status(errorCode.getHttpStatus())
                .body(ApiResponse.fail(errorCode.getCode(), ex.getMessage(), null));
    }

    /**
     * 处理参数绑定异常
     * @param ex 参数绑定异常
     * @return ApiResponse<List<FieldErrorItem>>
     */
    @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
    public ResponseEntity<ApiResponse<List<FieldErrorItem>>> handleBindException(BindException ex) {
        List<FieldErrorItem> errors = new ArrayList<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            errors.add(new FieldErrorItem(fieldError.getField(), fieldError.getDefaultMessage()));
        }
        ex.getBindingResult().getGlobalErrors()
                .forEach(error -> errors.add(new FieldErrorItem(error.getObjectName(), error.getDefaultMessage())));
        return badRequest(errors);
    }

    /**
     * 处理消息不可读异常
     * @param ex 消息不可读异常
     * @return ApiResponse<List<FieldErrorItem>>
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<List<FieldErrorItem>>> handleMessageNotReadable(HttpMessageNotReadableException ex) {
        List<FieldErrorItem> errors = new ArrayList<>();
        Throwable cause = ex.getCause();
        if (cause instanceof MismatchedInputException mismatch && !mismatch.getPath().isEmpty()) {
            String field = mismatch.getPath().stream()
                    .map(JsonMappingException.Reference::getFieldName)
                    .filter(Objects::nonNull)
                    .collect(Collectors.joining("."));
            errors.add(new FieldErrorItem(field.isEmpty() ? "body" : field, "参数格式或取值不合法"));
        }
        return badRequest(errors);
    }

    /**
     * 处理参数类型不匹配异常
     * @param ex 参数类型不匹配异常
     * @return ApiResponse<List<FieldErrorItem>>
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<List<FieldErrorItem>>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return badRequest(List.of(new FieldErrorItem(ex.getName(), "参数类型不正确")));
    }

    /**
     * 处理缺少请求参数异常
     * @param ex 缺少请求参数异常
     * @return ApiResponse<List<FieldErrorItem>>
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiResponse<List<FieldErrorItem>>> handleMissingParameter(MissingServletRequestParameterException ex) {
        return badRequest(List.of(new FieldErrorItem(ex.getParameterName(), "缺少必填参数")));
    }

    /**
     * 处理文件上传大小超出异常
     * @param ex 文件上传大小超出异常
     * @return ApiResponse<Void>
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleMaxUploadSize(MaxUploadSizeExceededException ex) {
        return ResponseEntity.status(ErrorCode.PAYLOAD_TOO_LARGE.getHttpStatus())
                .body(ApiResponse.fail(ErrorCode.PAYLOAD_TOO_LARGE));
    }

    /**
     * 处理方法级鉴权拒绝异常
     * @param ex 鉴权拒绝异常
     * @return ApiResponse<Void>
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDenied(AccessDeniedException ex) {
        return ResponseEntity.status(ErrorCode.FORBIDDEN.getHttpStatus())
                .body(ApiResponse.fail(ErrorCode.FORBIDDEN));
    }

    /**
     * 处理其他异常
     * @param ex 其他异常
     * @return ApiResponse<Void>
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception ex) {
        log.error("未捕获异常 traceId={}", MDC.get(TraceIdFilter.TRACE_ID), ex);
        return ResponseEntity.status(ErrorCode.INTERNAL_ERROR.getHttpStatus())
                .body(ApiResponse.fail(ErrorCode.INTERNAL_ERROR));
    }

    /**
     * 返回统一接口返回格式
     * @param errors 错误信息列表
     * @return ApiResponse<List<FieldErrorItem>>
     */
    private static ResponseEntity<ApiResponse<List<FieldErrorItem>>> badRequest(List<FieldErrorItem> errors) {
        ErrorCode errorCode = ErrorCode.BAD_REQUEST;
        return ResponseEntity.status(errorCode.getHttpStatus())
                .body(ApiResponse.fail(errorCode.getCode(), errorCode.getMessage(), errors));
    }
}
