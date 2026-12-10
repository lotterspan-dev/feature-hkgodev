package com.shopflow.catalog.infrastructure.audit;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.shopflow.common.audit.AuditQuery;
import com.shopflow.common.web.reactive.CorrelationWebFilter;

import reactor.core.publisher.Mono;

/** Đăng ký audit reactive, filter correlation và job dọn processed_messages, audit_events của catalog (T12, T13.3). */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class AuditPurgeConfiguration {

    @Bean
    ReactiveAuditAspect reactiveAuditAspect(DatabaseClient db, ReactiveTransactionManager transactions, Clock clock) {
        return new ReactiveAuditAspect(db, TransactionalOperator.create(transactions), clock);
    }

    @Bean
    CorrelationWebFilter correlationWebFilter() {
        return new CorrelationWebFilter();
    }

    /** GET /admin/audit (FR-15), cùng bộ lọc với 3 service servlet; ADMIN do SecurityWebFilterChain kiểm. */
    @RestController
    public static class AuditController {

        private final DatabaseClient db;
        private final Clock clock;

        AuditController(DatabaseClient db, Clock clock) {
            this.db = db;
            this.clock = clock;
        }

        @GetMapping("/admin/audit")
        public Mono<AuditQuery.Page> audit(@RequestParam(required = false) Instant from,
                @RequestParam(required = false) Instant to, @RequestParam(required = false) String action,
                @RequestParam(required = false) UUID actorId, @RequestParam(defaultValue = "0") int page,
                @RequestParam(defaultValue = "50") int size) {
            AuditQuery q;
            try {
                q = AuditQuery.of(from, to, action, actorId, page, size, clock.instant());
            } catch (RuntimeException e) {
                return Mono.error(e);
            }
            var spec = db.sql(q.sql())
                    .bind("from", LocalDateTime.ofInstant(q.from(), ZoneOffset.UTC))
                    .bind("to", LocalDateTime.ofInstant(q.to(), ZoneOffset.UTC))
                    .bind("limit", q.size() + 1)
                    .bind("offset", q.offset());
            if (q.action() != null) {
                spec = spec.bind("action", q.action());
            }
            if (q.actorId() != null) {
                spec = spec.bind("actorId", q.actorId().toString());
            }
            return spec.map((row, meta) -> new AuditQuery.Entry(
                            UUID.fromString(row.get("id", String.class)),
                            row.get("occurred_at", LocalDateTime.class).toInstant(ZoneOffset.UTC),
                            row.get("actor_id", String.class) == null ? null : UUID.fromString(row.get("actor_id", String.class)),
                            row.get("action", String.class), row.get("resource_type", String.class),
                            row.get("resource_id", String.class), row.get("details", String.class),
                            row.get("correlation_id", String.class)))
                    .all().collectList()
                    .map(rows -> {
                        boolean hasNext = rows.size() > q.size();
                        return new AuditQuery.Page(hasNext ? rows.subList(0, q.size()) : rows, q.page(), q.size(), hasNext);
                    });
        }
    }

    @Bean
    CatalogPurger catalogPurger(DatabaseClient db, Clock clock) {
        return new CatalogPurger(db, clock);
    }

    public static class CatalogPurger {

        private static final Logger log = LoggerFactory.getLogger(CatalogPurger.class);

        private final DatabaseClient db;
        private final Clock clock;

        CatalogPurger(DatabaseClient db, Clock clock) {
            this.db = db;
            this.clock = clock;
        }

        /** Chạy trên luồng của scheduler, không phải event loop, nên block() ở đây được phép. */
        @Scheduled(cron = "${shopflow.purge.messaging-cron:0 30 2 * * *}", zone = "Asia/Ho_Chi_Minh")
        public void purgeMessaging() {
            purge("processed_messages", "DELETE FROM processed_messages WHERE processed_at < :before LIMIT 1000",
                    Duration.ofDays(14));
        }

        @Scheduled(cron = "${shopflow.purge.audit-cron:0 0 3 * * SUN}", zone = "Asia/Ho_Chi_Minh")
        public void purgeAudit() {
            purge("audit_events", "DELETE FROM audit_events WHERE occurred_at < :before LIMIT 5000", Duration.ofDays(365));
        }

        long purge(String table, String sql, Duration age) {
            LocalDateTime before = LocalDateTime.ofInstant(clock.instant().minus(age), ZoneOffset.UTC);
            long total = 0;
            long deleted;
            do {
                deleted = db.sql(sql).bind("before", before).fetch().rowsUpdated().blockOptional().orElse(0L);
                total += deleted;
            } while (deleted > 0);
            log.info("purged {} rows from {} older than {}", total, table, before);
            return total;
        }
    }
}
