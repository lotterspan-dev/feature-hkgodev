package com.shopflow.catalog.infrastructure.audit;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.transaction.reactive.TransactionalOperator;

import com.shopflow.common.audit.AuditSupport;
import com.shopflow.common.audit.Audited;
import com.shopflow.common.id.UuidV7;
import com.shopflow.common.web.reactive.CorrelationWebFilter;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Audit reactive (11.1, T12.3): bọc Mono/Flux của method {@code @Audited}, ghi audit_events bằng R2DBC trong
 * cùng TransactionalOperator nên lỗi ở bất kỳ bước nào rollback cả dòng audit. Actor lấy từ
 * ReactiveSecurityContextHolder, correlation id từ Reactor Context; không dùng ThreadLocal.
 */
@Aspect
public class ReactiveAuditAspect {

    private static final Logger log = LoggerFactory.getLogger("audit");

    private final DatabaseClient db;
    private final TransactionalOperator tx;
    private final Clock clock;

    public ReactiveAuditAspect(DatabaseClient db, TransactionalOperator tx, Clock clock) {
        this.db = db;
        this.tx = tx;
        this.clock = clock;
    }

    @Around("@annotation(audited)")
    public Object audit(ProceedingJoinPoint pjp, Audited audited) throws Throwable {
        Method method = ((MethodSignature) pjp.getSignature()).getMethod();
        Object[] args = pjp.getArgs();
        Object returned = pjp.proceed();
        if (returned instanceof Mono<?> mono) {
            return auditMono(mono, audited, method, args);
        }
        if (returned instanceof Flux<?> flux) {
            return flux.concatWith(Mono.defer(() -> record(audited, method, args, null)).then(Mono.empty()))
                    .as(tx::transactional);
        }
        throw new IllegalStateException("@Audited in catalog-service needs a Mono or Flux: " + method);
    }

    private <T> Mono<T> auditMono(Mono<T> mono, Audited audited, Method method, Object[] args) {
        return mono.flatMap(value -> record(audited, method, args, value).thenReturn(value))
                .switchIfEmpty(Mono.defer(() -> record(audited, method, args, null)).then(Mono.empty()))
                .doOnError(e -> log.info("audit action={} outcome={}", audited.action(), e.getClass().getSimpleName()))
                .as(tx::transactional);
    }

    private Mono<Void> record(Audited audited, Method method, Object[] args, Object result) {
        String resourceId = AuditSupport.resourceId(audited, method, args, result);
        if (resourceId == null) {
            return Mono.empty();
        }
        Mono<Optional<UUID>> actor = ReactiveSecurityContextHolder.getContext()
                .map(c -> Optional.ofNullable(c.getAuthentication() == null ? null
                        : AuditSupport.actorId(c.getAuthentication().getPrincipal())))
                .defaultIfEmpty(Optional.empty());
        return Mono.zip(actor, CorrelationWebFilter.current()).flatMap(t -> {
            var spec = db.sql("""
                    INSERT INTO audit_events (id, occurred_at, actor_id, action, resource_type, resource_id, details, correlation_id)
                    VALUES (:id, :at, :actor, :action, :type, :resource, NULL, :correlation)""")
                    .bind("id", UuidV7.generate(clock).toString())
                    .bind("at", LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC))
                    .bind("action", audited.action())
                    .bind("type", audited.resourceType())
                    .bind("resource", resourceId)
                    .bind("correlation", t.getT2());
            spec = t.getT1().isPresent() ? spec.bind("actor", t.getT1().get().toString())
                    : spec.bindNull("actor", String.class);
            log.info("audit action={} actor={} resourceId={} outcome=SUCCESS", audited.action(),
                    t.getT1().orElse(null), resourceId);
            return spec.then();
        });
    }
}
