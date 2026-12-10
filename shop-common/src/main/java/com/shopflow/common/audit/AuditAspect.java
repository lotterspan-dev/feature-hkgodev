package com.shopflow.common.audit;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import com.shopflow.common.correlation.CorrelationIds;
import com.shopflow.common.id.UuidV7;

/**
 * Audit cho 3 service servlet (11.1, 5.10, FR-15). Mỗi lần gọi ghi một dòng log; chỉ lần thành công ghi thêm
 * một dòng {@code audit_events}. JdbcTemplate tham gia transaction đang mở nên business rollback thì dòng audit
 * cũng mất; method tự quản transaction (TransactionTemplate) đã commit khi trả về, nên ném lỗi = không có dòng.
 */
@Aspect
public class AuditAspect {

    private static final Logger log = LoggerFactory.getLogger("audit");

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public AuditAspect(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Around("@annotation(audited)")
    public Object audit(ProceedingJoinPoint pjp, Audited audited) throws Throwable {
        Method method = ((MethodSignature) pjp.getSignature()).getMethod();
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        UUID actor = auth == null ? null : AuditSupport.actorId(auth.getPrincipal());
        long start = System.nanoTime();
        String outcome = "SUCCESS";
        Object result = null;
        try {
            result = pjp.proceed();
            String resourceId = AuditSupport.resourceId(audited, method, pjp.getArgs(), result);
            if (resourceId == null) {
                return result;
            }
            Instant now = clock.instant();
            jdbc.update("""
                    INSERT INTO audit_events (id, occurred_at, actor_id, action, resource_type, resource_id, details, correlation_id)
                    VALUES (?, ?, ?, ?, ?, ?, NULL, ?)""",
                    UuidV7.generate(clock).toString(), LocalDateTime.ofInstant(now, ZoneOffset.UTC), actor == null ? null : actor.toString(),
                    audited.action(), audited.resourceType(),
                    resourceId, CorrelationIds.currentOrNew());
            return result;
        } catch (Throwable e) {
            outcome = e.getClass().getSimpleName();
            throw e;
        } finally {
            log.info("audit action={} actor={} resourceId={} outcome={} durationMs={}", audited.action(), actor,
                    AuditSupport.resourceId(audited, method, pjp.getArgs(), result), outcome,
                    (System.nanoTime() - start) / 1_000_000);
        }
    }
}
