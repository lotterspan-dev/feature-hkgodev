package com.shopflow.common.messaging;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionOperations;

import com.shopflow.contracts.Topics;

/**
 * Gửi outbox lên Kafka (8.2, T07.1). Mỗi lượt là một transaction:
 * {@code SELECT ... FOR UPDATE SKIP LOCKED} tối đa 100 dòng chưa gửi theo created_at, gửi từng dòng (khóa
 * Kafka = aggregate_id, topic suy từ type, C8), chờ broker xác nhận, rồi đặt published_at.
 *
 * <ul>
 * <li>Chỉ đọc được dòng đã commit, nên sự kiện chỉ đi sau khi transaction nghiệp vụ commit.</li>
 * <li>SKIP LOCKED: hai instance chạy song song không lấy cùng một dòng.</li>
 * <li>Chết giữa chừng: transaction rollback, published_at vẫn NULL, lượt sau gửi lại (at-least-once;
 * consumer chống trùng bằng processed_messages với messageId = id của dòng).</li>
 * </ul>
 */
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    static final int BATCH = 100;

    private final JdbcClient jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final TransactionOperations transactions;

    public OutboxPublisher(JdbcClient jdbc, KafkaTemplate<String, String> kafka, TransactionOperations transactions) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.transactions = transactions;
    }

    private record Row(UUID id, UUID aggregateId, String type, String payload, String correlationId,
            LocalDateTime createdAt) {
    }

    @Scheduled(fixedDelayString = "${outbox.poll-interval:500ms}")
    public void poll() {
        try {
            int sent;
            do {
                sent = publishBatch();
            } while (sent == BATCH);
        } catch (RuntimeException e) {
            log.warn("Outbox publish failed, will retry: {}", e.getMessage());
        }
    }

    /** @return số dòng đã gửi trong lượt này */
    public int publishBatch() {
        Integer sent = transactions.execute(status -> {
            List<Row> rows = jdbc.sql("""
                    SELECT id, aggregate_id, type, payload, correlation_id, created_at FROM outbox_events
                    WHERE published_at IS NULL ORDER BY created_at, id LIMIT :limit FOR UPDATE SKIP LOCKED""")
                    .param("limit", BATCH)
                    .query((rs, n) -> new Row(UUID.fromString(rs.getString("id")),
                            UUID.fromString(rs.getString("aggregate_id")), rs.getString("type"), rs.getString("payload"),
                            rs.getString("correlation_id"), rs.getObject("created_at", LocalDateTime.class)))
                    .list();
            if (rows.isEmpty()) {
                return 0;
            }
            var futures = new ArrayList<CompletableFuture<?>>(rows.size());
            for (Row row : rows) {
                String value = MessageEnvelopes.write(row.id(), row.type(), row.createdAt().toInstant(ZoneOffset.UTC),
                        row.correlationId(), row.payload());
                futures.add(kafka.send(Topics.forType(row.type()), row.aggregateId().toString(), value));
            }
            awaitAll(futures);
            jdbc.sql("UPDATE outbox_events SET published_at = UTC_TIMESTAMP(6) WHERE id IN (:ids)")
                    .param("ids", rows.stream().map(r -> r.id().toString()).toList())
                    .update();
            return rows.size();
        });
        return sent == null ? 0 : sent;
    }

    private static void awaitAll(List<CompletableFuture<?>> futures) {
        try {
            CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).get(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while publishing outbox", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("Kafka did not acknowledge outbox batch", e);
        }
    }
}
