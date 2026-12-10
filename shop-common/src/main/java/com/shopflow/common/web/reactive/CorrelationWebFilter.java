package com.shopflow.common.web.reactive;

import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;

import com.shopflow.common.correlation.CorrelationIds;

import reactor.core.publisher.Mono;

/**
 * Cổng vào reactive (18.1, NFR-09): correlation id hợp lệ từ header hoặc sinh mới, trả lại ở header phản hồi,
 * đặt vào exchange attribute và Reactor Context (không dùng MDC/ThreadLocal); luôn có Content-Language.
 */
public class CorrelationWebFilter implements WebFilter, Ordered {

    public static final String ATTRIBUTE = CorrelationWebFilter.class.getName() + ".id";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String id = CorrelationIds.sanitize(exchange.getRequest().getHeaders().getFirst(CorrelationIds.HEADER));
        exchange.getAttributes().put(ATTRIBUTE, id);
        var headers = exchange.getResponse().getHeaders();
        headers.set(CorrelationIds.HEADER, id);
        var locale = exchange.getLocaleContext().getLocale();
        headers.set(HttpHeaders.CONTENT_LANGUAGE, locale != null && "en".equals(locale.getLanguage()) ? "en" : "vi");
        return chain.filter(exchange).contextWrite(ctx -> ctx.put(CorrelationIds.MDC_KEY, id));
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    /** Correlation id của request đang chạy, hoặc id mới khi không có (Kafka listener, test). */
    public static Mono<String> current() {
        return Mono.deferContextual(ctx -> Mono.just(ctx.getOrDefault(CorrelationIds.MDC_KEY, CorrelationIds.newId())));
    }

    public static String of(ServerWebExchange exchange) {
        Object id = exchange.getAttribute(ATTRIBUTE);
        return id == null ? CorrelationIds.newId() : id.toString();
    }
}
