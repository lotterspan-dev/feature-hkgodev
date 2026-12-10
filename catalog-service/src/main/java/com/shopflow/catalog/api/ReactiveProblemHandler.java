package com.shopflow.catalog.api;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.ServerWebInputException;

import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;
import com.shopflow.common.web.reactive.CorrelationWebFilter;

/**
 * Lỗi WebFlux thành application/problem+json có {@code code}, {@code correlationId} (6.5, 6.7), giống
 * handler servlet ở shop-common. Chi tiết lỗi không dự kiến chỉ nằm trong log.
 */
@RestControllerAdvice
public class ReactiveProblemHandler {

    private static final Logger log = LoggerFactory.getLogger(ReactiveProblemHandler.class);

    private final MessageSource messages;

    public ReactiveProblemHandler(MessageSource messages) {
        this.messages = messages;
    }

    @ExceptionHandler(DomainException.class)
    ResponseEntity<ProblemDetail> domain(DomainException ex, ServerWebExchange exchange) {
        Locale locale = locale(exchange);
        ProblemDetail body = problem(ex.code(), locale, exchange);
        if (!ex.violations().isEmpty()) {
            body.setProperty("errors", ex.violations().stream().map(v -> Map.of("field", v.field(),
                    "message", messages.getMessage(v.messageKey(), null, v.messageKey(), locale))).toList());
        }
        log.info("Domain error {}: {}", ex.code(), ex.getMessage());
        return ResponseEntity.status(ex.code().httpStatus()).body(body);
    }

    @ExceptionHandler(WebExchangeBindException.class)
    ResponseEntity<ProblemDetail> binding(WebExchangeBindException ex, ServerWebExchange exchange) {
        Locale locale = locale(exchange);
        ProblemDetail body = problem(ErrorCode.VALIDATION_FAILED, locale, exchange);
        body.setProperty("errors", ex.getFieldErrors().stream()
                .map(e -> Map.of("field", e.getField(), "message", messages.getMessage(e, locale))).toList());
        return ResponseEntity.badRequest().body(body);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    ResponseEntity<ProblemDetail> methodValidation(HandlerMethodValidationException ex, ServerWebExchange exchange) {
        Locale locale = locale(exchange);
        ProblemDetail body = problem(ErrorCode.VALIDATION_FAILED, locale, exchange);
        body.setProperty("errors", ex.getParameterValidationResults().stream()
                .flatMap(r -> r.getResolvableErrors().stream().map(e -> Map.of(
                        "field", e instanceof FieldError fe ? fe.getField()
                                : String.valueOf(r.getMethodParameter().getParameterName()),
                        "message", messages.getMessage(e, locale))))
                .toList());
        return ResponseEntity.badRequest().body(body);
    }

    @ExceptionHandler(ServerWebInputException.class)
    ResponseEntity<ProblemDetail> input(ServerWebInputException ex, ServerWebExchange exchange) {
        ProblemDetail body = problem(ErrorCode.VALIDATION_FAILED, locale(exchange), exchange);
        body.setProperty("errors", List.of(Map.of("field", ex.getMethodParameter() == null ? "request"
                : String.valueOf(ex.getMethodParameter().getParameterName()),
                "message", messages.getMessage("validation.type.mismatch", null, "invalid", locale(exchange)))));
        return ResponseEntity.badRequest().body(body);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ProblemDetail> status(ResponseStatusException ex, ServerWebExchange exchange) {
        ErrorCode code = ex.getStatusCode().value() == 404 ? ErrorCode.NOT_FOUND
                : ex.getStatusCode().is4xxClientError() ? ErrorCode.VALIDATION_FAILED : ErrorCode.INTERNAL_ERROR;
        ProblemDetail body = problem(code, locale(exchange), exchange);
        body.setStatus(ex.getStatusCode().value());
        return ResponseEntity.status(ex.getStatusCode()).body(body);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> unexpected(Exception ex, ServerWebExchange exchange) {
        log.error("Unexpected error", ex);
        return ResponseEntity.internalServerError().body(problem(ErrorCode.INTERNAL_ERROR, locale(exchange), exchange));
    }

    private ProblemDetail problem(ErrorCode code, Locale locale, ServerWebExchange exchange) {
        String text = messages.getMessage(code.messageKey(), null, code.name(), locale);
        ProblemDetail body = ProblemDetail.forStatus(code.httpStatus());
        body.setTitle(text);
        body.setDetail(text);
        body.setProperty("code", code.name());
        body.setProperty("correlationId", CorrelationWebFilter.of(exchange));
        return body;
    }

    private static Locale locale(ServerWebExchange exchange) {
        Locale locale = exchange.getLocaleContext().getLocale();
        return locale == null ? Locale.forLanguageTag("vi") : locale;
    }
}
