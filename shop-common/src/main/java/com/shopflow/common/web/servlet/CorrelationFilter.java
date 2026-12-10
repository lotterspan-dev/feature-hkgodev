package com.shopflow.common.web.servlet;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.LocaleResolver;

import com.shopflow.common.correlation.CorrelationIds;

/**
 * Cổng vào của mọi request servlet (18.1, 6.9): lấy {@code X-Correlation-Id} hợp lệ hoặc sinh mới, đặt vào MDC
 * và trả lại ở header phản hồi; luôn trả {@code Content-Language} theo ngôn ngữ đã chọn (NFR-09).
 */
public class CorrelationFilter extends OncePerRequestFilter implements Ordered {

    private final LocaleResolver locales;

    public CorrelationFilter(LocaleResolver locales) {
        this.locales = locales;
    }

    /** Trước Spring Security, để cả lỗi 401/403 cũng có correlation id. */
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String correlationId = CorrelationIds.sanitize(request.getHeader(CorrelationIds.HEADER));
        MDC.put(CorrelationIds.MDC_KEY, correlationId);
        response.setHeader(CorrelationIds.HEADER, correlationId);
        response.setHeader(HttpHeaders.CONTENT_LANGUAGE, locales.resolveLocale(request).getLanguage());
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(CorrelationIds.MDC_KEY);
            MDC.remove(CorrelationIds.MDC_USER_KEY);
        }
    }
}
