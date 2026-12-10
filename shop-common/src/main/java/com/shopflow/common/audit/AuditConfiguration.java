package com.shopflow.common.audit;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Audit, đo thời gian, API GET /admin/audit và job dọn dữ liệu cho 3 service servlet (11.1, 11.2, T12, T13.3).
 * Quyền ADMIN cho {@code /admin/**} do SecurityFilterChain của từng service kiểm.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class AuditConfiguration {

    @Bean
    AuditAspect auditAspect(JdbcTemplate jdbc, Clock clock) {
        return new AuditAspect(jdbc, clock);
    }

    @Bean
    TimingAspect timingAspect(@Value("${shopflow.timing.warn-ms:200}") long thresholdMs) {
        return new TimingAspect(thresholdMs);
    }

    @Bean
    DataPurger dataPurger(JdbcTemplate jdbc, Clock clock,
            @Value("${shopflow.purge.messaging-tables:true}") boolean messagingTables) {
        return new DataPurger(jdbc, clock, messagingTables);
    }

    @RestController
    public static class AuditController {

        private final NamedParameterJdbcTemplate jdbc;
        private final Clock clock;

        AuditController(NamedParameterJdbcTemplate jdbc, Clock clock) {
            this.jdbc = jdbc;
            this.clock = clock;
        }

        @GetMapping("/admin/audit")
        public AuditQuery.Page audit(@RequestParam(required = false) Instant from,
                @RequestParam(required = false) Instant to, @RequestParam(required = false) String action,
                @RequestParam(required = false) UUID actorId, @RequestParam(defaultValue = "0") int page,
                @RequestParam(defaultValue = "50") int size) {
            AuditQuery q = AuditQuery.of(from, to, action, actorId, page, size, clock.instant());
            var params = new HashMap<String, Object>();
            params.put("from", LocalDateTime.ofInstant(q.from(), ZoneOffset.UTC));
            params.put("to", LocalDateTime.ofInstant(q.to(), ZoneOffset.UTC));
            params.put("action", q.action());
            params.put("actorId", q.actorId() == null ? null : q.actorId().toString());
            params.put("limit", q.size() + 1);
            params.put("offset", q.offset());
            var rows = jdbc.query(q.sql(), params, (rs, i) -> new AuditQuery.Entry(
                    UUID.fromString(rs.getString("id")), rs.getObject("occurred_at", LocalDateTime.class).toInstant(ZoneOffset.UTC),
                    rs.getString("actor_id") == null ? null : UUID.fromString(rs.getString("actor_id")),
                    rs.getString("action"), rs.getString("resource_type"), rs.getString("resource_id"),
                    rs.getString("details"), rs.getString("correlation_id")));
            boolean hasNext = rows.size() > q.size();
            return new AuditQuery.Page(hasNext ? rows.subList(0, q.size()) : rows, q.page(), q.size(), hasNext);
        }
    }

    /**
     * Dọn theo lô (T13.3): outbox đã gửi quá 7 ngày và processed_messages quá 14 ngày (lô 1.000, 02:30 mỗi ngày);
     * audit_events quá 365 ngày (lô 5.000, 03:00 Chủ nhật). Chỉ xóa dòng quá hạn; log số dòng đã xóa.
     */
    public static class DataPurger {

        private static final Logger log = LoggerFactory.getLogger(DataPurger.class);

        private final JdbcTemplate jdbc;
        private final Clock clock;
        private final boolean messagingTables;

        DataPurger(JdbcTemplate jdbc, Clock clock, boolean messagingTables) {
            this.jdbc = jdbc;
            this.clock = clock;
            this.messagingTables = messagingTables;
        }

        @Scheduled(cron = "${shopflow.purge.messaging-cron:0 30 2 * * *}", zone = "Asia/Ho_Chi_Minh")
        public void purgeMessaging() {
            if (!messagingTables) {
                return;
            }
            Instant now = clock.instant();
            purge("outbox_events", "DELETE FROM outbox_events WHERE published_at IS NOT NULL AND published_at < ? LIMIT 1000",
                    now.minus(Duration.ofDays(7)));
            purge("processed_messages", "DELETE FROM processed_messages WHERE processed_at < ? LIMIT 1000",
                    now.minus(Duration.ofDays(14)));
        }

        @Scheduled(cron = "${shopflow.purge.audit-cron:0 0 3 * * SUN}", zone = "Asia/Ho_Chi_Minh")
        public void purgeAudit() {
            purge("audit_events", "DELETE FROM audit_events WHERE occurred_at < ? LIMIT 5000",
                    clock.instant().minus(Duration.ofDays(365)));
        }

        /** Mỗi lô một câu DELETE (autocommit), lặp đến khi hết, để không giữ khóa lâu. */
        public long purge(String table, String sql, Instant before) {
            long total = 0;
            int deleted;
            do {
                deleted = jdbc.update(sql, LocalDateTime.ofInstant(before, ZoneOffset.UTC));
                total += deleted;
            } while (deleted > 0);
            log.info("purged {} rows from {} older than {}", total, table, before);
            return total;
        }
    }
}
