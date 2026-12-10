package com.shopflow.common.web.servlet;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import com.shopflow.common.correlation.CorrelationIds;
import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;

/**
 * Mọi lỗi của service servlet thành {@code application/problem+json} (RFC 9457, Detail Design 6.5, 6.7)
 * với hai thuộc tính thêm: {@code code} ({@link ErrorCode}) và {@code correlationId}; lỗi validate có
 * thêm {@code errors: [{field, message}]}.
 *
 * <p>Kế thừa {@link ResponseEntityExceptionHandler} để các lỗi của Spring MVC (405, 415, body sai...)
 * giữ đúng HTTP status. Lỗi framework 4xx ngoài 404 mang code {@code VALIDATION_FAILED}.
 *
 * <p>Service dùng bằng {@code @Import(ProblemDetailsExceptionHandler.class)}. Chuỗi hiển thị lấy từ
 * {@link MessageSource} theo khóa {@code error.<CODE>} và ngôn ngữ của request (6.9); thiếu khóa thì
 * dùng tên mã. Lỗi không dự kiến chỉ ghi chi tiết vào log, phản hồi không lộ stack trace.
 */
@RestControllerAdvice
public class ProblemDetailsExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ProblemDetailsExceptionHandler.class);

    private final MessageSource messages;

    public ProblemDetailsExceptionHandler(MessageSource messages) {
        this.messages = messages;
        setMessageSource(messages);
    }

    @ExceptionHandler(DomainException.class)
    ResponseEntity<Object> handleDomain(DomainException ex) {
        Locale locale = LocaleContextHolder.getLocale();
        ProblemDetail body = problem(ex.code(), locale);
        if (!ex.violations().isEmpty()) {
            body.setProperty("errors", ex.violations().stream()
                    .map(v -> Map.of("field", v.field(),
                            "message", messages.getMessage(v.messageKey(), null, v.messageKey(), locale)))
                    .toList());
        }
        if (ex.code() == ErrorCode.INTERNAL_ERROR) {
            log.error("Domain error {}: {}", ex.code(), ex.getMessage(), ex);
        } else {
            log.info("Domain error {}: {}", ex.code(), ex.getMessage());
        }
        return ResponseEntity.status(ex.code().httpStatus()).body(body);
    }

    /** Sai kiểu tham số đường dẫn, ví dụ variantId không phải UUID. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Object> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        ProblemDetail body = problem(ErrorCode.VALIDATION_FAILED, LocaleContextHolder.getLocale());
        body.setProperty("errors", List.of(Map.of("field", ex.getName(),
                "message", messages.getMessage("validation.type.mismatch", null, "invalid value",
                        LocaleContextHolder.getLocale()))));
        return ResponseEntity.badRequest().body(body);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> handleUnexpected(Exception ex) {
        log.error("Unexpected error", ex);
        return ResponseEntity.internalServerError()
                .body(problem(ErrorCode.INTERNAL_ERROR, LocaleContextHolder.getLocale()));
    }

    @Override
    protected @Nullable ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Locale locale = LocaleContextHolder.getLocale();
        ProblemDetail body = problem(ErrorCode.VALIDATION_FAILED, locale);
        body.setProperty("errors", ex.getBindingResult().getFieldErrors().stream()
                .map(e -> fieldError(e.getField(), e, locale))
                .toList());
        return handleExceptionInternal(ex, body, headers, status, request);
    }

    @Override
    protected @Nullable ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Locale locale = LocaleContextHolder.getLocale();
        ProblemDetail body = problem(ErrorCode.VALIDATION_FAILED, locale);
        body.setProperty("errors", ex.getParameterValidationResults().stream()
                .flatMap(r -> r.getResolvableErrors().stream()
                        .map(e -> fieldError(fieldName(r.getMethodParameter().getParameterName(), e), e, locale)))
                .toList());
        return handleExceptionInternal(ex, body, HttpHeaders.EMPTY, HttpStatus.BAD_REQUEST, request);
    }

    /** Thêm code và correlationId cho mọi lỗi framework mà lớp cha tạo ra. */
    @Override
    protected ResponseEntity<Object> createResponseEntity(@Nullable Object body, HttpHeaders headers,
            HttpStatusCode statusCode, WebRequest request) {
        if (body instanceof ProblemDetail problem
                && (problem.getProperties() == null || !problem.getProperties().containsKey("code"))) {
            ErrorCode code = statusCode.value() == 404 ? ErrorCode.NOT_FOUND
                    : statusCode.is4xxClientError() ? ErrorCode.VALIDATION_FAILED : ErrorCode.INTERNAL_ERROR;
            problem.setProperty("code", code.name());
            problem.setProperty("correlationId", CorrelationIds.currentOrNew());
        }
        return super.createResponseEntity(body, headers, statusCode, request);
    }

    private ProblemDetail problem(ErrorCode code, Locale locale) {
        String text = messages.getMessage(code.messageKey(), null, code.name(), locale);
        ProblemDetail body = ProblemDetail.forStatus(code.httpStatus());
        body.setTitle(text);
        body.setDetail(text);
        body.setProperty("code", code.name());
        body.setProperty("correlationId", CorrelationIds.currentOrNew());
        return body;
    }

    private Map<String, String> fieldError(String field, MessageSourceResolvable error, Locale locale) {
        return Map.of("field", field, "message", messages.getMessage(error, locale));
    }

    private static String fieldName(@Nullable String parameter, MessageSourceResolvable error) {
        if (error instanceof FieldError fe) {
            return fe.getField();
        }
        return parameter == null ? "request" : parameter;
    }
}
