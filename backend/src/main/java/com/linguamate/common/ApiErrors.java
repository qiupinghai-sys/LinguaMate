package com.linguamate.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.slf4j.MDC;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.List;

@RestControllerAdvice
class ApiErrors {
    record Field(String field, String message) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record ErrorBody(String code, String message, String requestId, List<Field> fields, Instant retryAt) {}

    @ExceptionHandler(ApiFailure.class)
    ResponseEntity<ErrorBody> business(ApiFailure failure) {
        var code = failure.code;
        String text = switch (code.status) {
            case 400 -> "请求参数或链接无效";
            case 401 -> "请检查登录信息";
            case 403 -> "暂时无法访问";
            case 404 -> "内容不可用";
            case 409 -> "状态已变化，请刷新后重试";
            case 429 -> "已达到使用限制";
            case 503 -> "服务暂不可用";
            default -> "处理失败，请稍后重试";
        };
        return respond(code.status, code.name(), text, null, failure.retryAt);
    }

    @ExceptionHandler(BindException.class)
    ResponseEntity<ErrorBody> validation(BindException ex) {
        var fields = ex.getFieldErrors().stream()
            .map(e -> new Field(e.getField(), "请检查输入格式或范围")).toList();
        return respond(400, "VALIDATION_ERROR", "请检查输入", fields, null);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorBody> handle(Exception ex) {
        if (ex instanceof ErrorResponse err && err.getStatusCode().is4xxClientError()) {
            int status = err.getStatusCode().value();
            if (status == 404) return business(new ApiFailure(ApiFailure.Code.RESOURCE_NOT_FOUND));
            return respond(status, "VALIDATION_ERROR", "请求格式或方法不正确", null, null);
        }
        if (ex instanceof HttpMessageNotReadableException || ex instanceof MethodArgumentTypeMismatchException)
            return business(new ApiFailure(ApiFailure.Code.VALIDATION_ERROR));
        return business(new ApiFailure(ApiFailure.Code.INTERNAL_ERROR));
    }

    private ResponseEntity<ErrorBody> respond(int status, String code, String text, List<Field> fields, Instant retry) {
        return ResponseEntity.status(status).body(new ErrorBody(code, text, MDC.get("requestId"), fields, retry));
    }
}
