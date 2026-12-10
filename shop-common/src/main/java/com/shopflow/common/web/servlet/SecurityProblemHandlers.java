package com.shopflow.common.web.servlet;

import java.io.IOException;
import java.util.LinkedHashMap;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

import com.shopflow.common.correlation.CorrelationIds;
import com.shopflow.common.error.ErrorCode;

import tools.jackson.databind.json.JsonMapper;

/**
 * 401 UNAUTHENTICATED và 403 ACCESS_DENIED dạng problem+json có {@code code} và {@code correlationId}
 * (6.5, 6.7), giống lỗi của controller. Không ghi lý do chi tiết (token sai ở đâu) ra phản hồi.
 */
public class SecurityProblemHandlers implements AuthenticationEntryPoint, AccessDeniedHandler {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final MessageSource messages;

    public SecurityProblemHandlers(MessageSource messages) {
        this.messages = messages;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException e)
            throws IOException {
        response.setHeader("WWW-Authenticate", "Bearer");
        write(response, ErrorCode.UNAUTHENTICATED);
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException e)
            throws IOException {
        write(response, ErrorCode.ACCESS_DENIED);
    }

    private void write(HttpServletResponse response, ErrorCode code) throws IOException {
        String text = messages.getMessage(code.messageKey(), null, code.name(), LocaleContextHolder.getLocale());
        var body = new LinkedHashMap<String, Object>();
        body.put("type", "about:blank");
        body.put("title", text);
        body.put("status", code.httpStatus());
        body.put("detail", text);
        body.put("code", code.name());
        body.put("correlationId", CorrelationIds.currentOrNew());
        response.setStatus(code.httpStatus());
        response.setCharacterEncoding("UTF-8");
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.getWriter().write(JSON.writeValueAsString(body));
    }
}
