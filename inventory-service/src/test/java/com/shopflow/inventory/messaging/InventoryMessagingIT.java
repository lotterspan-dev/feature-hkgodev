package com.shopflow.inventory.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;

import com.shopflow.common.messaging.MessageEnvelopes;
import com.shopflow.contracts.Topics;
import com.shopflow.contracts.inventory.ReservationCommands.CommitReservation;
import com.shopflow.contracts.inventory.ReservationCommands.Line;
import com.shopflow.contracts.inventory.ReservationCommands.ReleaseReservation;
import com.shopflow.contracts.inventory.ReservationCommands.ReserveStock;
import com.shopflow.inventory.support.InventoryITConfiguration;
import com.shopflow.inventory.support.StockProbe;

import tools.jackson.databind.json.JsonMapper;

/**
 * T07.1–T07.3 trên MariaDB và Kafka thật: lệnh gửi trùng xử lý một lần (NFR-02), ReleaseReservation gửi lại
 * không cộng on_hand hai lần, outbox được publisher gửi lên broker, message hỏng vào DLT sau 3 lần thử.
 */
@SpringBootTest(properties = {"outbox.publisher.enabled=true", "spring.kafka.listener.auto-startup=true",
        "outbox.poll-interval=100ms"})
@EmbeddedKafka(partitions = 1, bootstrapServersProperty = "spring.kafka.bootstrap-servers")
@Import(InventoryITConfiguration.class)
class InventoryMessagingIT {

    private static final Duration WAIT = Duration.ofSeconds(30);

    @Autowired KafkaTemplate<String, String> kafka;
    @Autowired ConsumerFactory<String, String> consumers;
    @Autowired JsonMapper json;
    @Autowired StockProbe probe;
    @Autowired JdbcClient jdbc;

    @Test
    void duplicatesAreProcessedOnceAndResultsArePublished() {
        UUID variant = probe.item(10);
        UUID order = UUID.randomUUID();
        UUID reserveId = UUID.randomUUID();
        var reserve = new ReserveStock(order, List.of(new Line(variant, 3)), 900);
        send(reserveId, ReserveStock.TYPE, order, reserve);
        send(reserveId, ReserveStock.TYPE, order, reserve);                       // cùng messageId
        send(UUID.randomUUID(), ReserveStock.TYPE, order, reserve);                // lệnh gửi lại, id mới
        send(UUID.randomUUID(), CommitReservation.TYPE, order, new CommitReservation(order));
        await().atMost(WAIT).until(() -> "COMMITTED/-".equals(probe.reservationStatus(order)));
        assertThat(probe.level(variant).onHand()).isEqualTo(7);
        assertThat(probe.level(variant).reserved()).isZero();

        UUID release1 = UUID.randomUUID();
        UUID release2 = UUID.randomUUID();
        send(release1, ReleaseReservation.TYPE, order, new ReleaseReservation(order, "CUSTOMER_CANCELLED"));
        send(release2, ReleaseReservation.TYPE, order, new ReleaseReservation(order, "CUSTOMER_CANCELLED"));
        await().atMost(WAIT).until(() -> processed(release2));
        assertThat(probe.reservationStatus(order)).isEqualTo("RELEASED/CUSTOMER_CANCELLED");
        assertThat(probe.level(variant).onHand()).as("on_hand cộng lại đúng một lần").isEqualTo(10);
        var ledger = probe.ledger(variant, 10);
        assertThat(ledger.onHand()).isEqualTo(10);
        assertThat(ledger.reserved()).isZero();

        assertThat(types(order)).as("thứ tự ghi outbox giữ được cả khi cùng mili-giây").containsExactly("StockReserved", "StockReserved", "ReservationCommitted",
                "ReservationReleased");
        await().atMost(WAIT).until(() -> jdbc.sql(
                "SELECT COUNT(*) FROM outbox_events WHERE aggregate_id = :id AND published_at IS NULL")
                .param("id", order.toString()).query(Integer.class).single() == 0);
    }

    @Test
    void brokenMessageGoesToDeadLetterTopic() {
        String marker = "broken-" + UUID.randomUUID();
        kafka.send(Topics.INVENTORY_COMMANDS, marker, "{not json");
        try (Consumer<String, String> consumer = consumers.createConsumer("dlt-check-" + marker, null)) {
            var partition = new TopicPartition(Topics.INVENTORY_COMMANDS_DLT, 0);
            await().atMost(Duration.ofSeconds(60)).until(() -> {
                try {
                    consumer.assign(List.of(partition));
                    consumer.seekToBeginning(List.of(partition));
                    for (var record : consumer.poll(Duration.ofSeconds(1))) {
                        if (marker.equals(record.key())) {
                            return true;
                        }
                    }
                } catch (RuntimeException topicNotYetCreated) {
                    return false;
                }
                return false;
            });
        }
    }

    private void send(UUID messageId, String type, UUID orderId, Object payload) {
        kafka.send(Topics.INVENTORY_COMMANDS, orderId.toString(), MessageEnvelopes.write(messageId, type,
                Instant.now(), "it-" + messageId, json.writeValueAsString(payload)));
    }

    private boolean processed(UUID messageId) {
        return jdbc.sql("SELECT COUNT(*) FROM processed_messages WHERE message_id = :id")
                .param("id", messageId.toString()).query(Integer.class).single() == 1;
    }

    private List<String> types(UUID orderId) {
        return jdbc.sql("SELECT type FROM outbox_events WHERE aggregate_id = :id ORDER BY created_at, id")
                .param("id", orderId.toString()).query(String.class).list();
    }
}
