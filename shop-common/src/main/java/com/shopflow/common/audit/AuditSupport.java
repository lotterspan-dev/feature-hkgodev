package com.shopflow.common.audit;

import java.lang.reflect.Method;
import java.util.UUID;

import org.springframework.context.expression.MethodBasedEvaluationContext;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.expression.Expression;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.security.oauth2.jwt.Jwt;

/** Phần dùng chung của AuditAspect servlet và reactive: tính resourceId, đọc actor từ JWT. */
public final class AuditSupport {

    public static final int MAX_RESOURCE_ID = 64;

    private static final SpelExpressionParser PARSER = new SpelExpressionParser();
    private static final ParameterNameDiscoverer NAMES = new DefaultParameterNameDiscoverer();

    private AuditSupport() {
    }

    /** @return null khi biểu thức cho null: không có gì thay đổi, không ghi dòng audit */
    public static String resourceId(Audited audited, Method method, Object[] args, Object result) {
        try {
            var context = new MethodBasedEvaluationContext(null, method, args, NAMES);
            context.setVariable("result", result);
            Expression expression = PARSER.parseExpression(audited.resourceId());
            Object value = expression.getValue(context);
            if (value == null) {
                return null;
            }
            String text = value.toString();
            return text.length() > MAX_RESOURCE_ID ? text.substring(0, MAX_RESOURCE_ID) : text;
        } catch (RuntimeException e) {
            return "-";
        }
    }

    /** {@code sub} là UUID người dùng; principal khác (job, test không JWT) thì không có actor. */
    public static UUID actorId(Object principal) {
        if (principal instanceof Jwt jwt) {
            try {
                return UUID.fromString(jwt.getSubject());
            } catch (RuntimeException e) {
                return null;
            }
        }
        return null;
    }
}
