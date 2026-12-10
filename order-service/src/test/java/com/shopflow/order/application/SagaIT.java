package com.shopflow.order.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.transaction.support.TransactionTemplate;

import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;
import com.shopflow.common.messaging.MessageEnvelopes;
import com.shopflow.contracts.Topics;
import com.shopflow.contracts.inventory.ReservationEvents.ReservationCommitFailed;
import com.shopflow.contracts.inventory.ReservationEvents.ReservationReleased;
import com.shopflow.contracts.inventory.ReservationEvents.Shortage;
import com.shopflow.contracts.inventory.ReservationEvents.StockReservationFailed;
import com.shopflow.contracts.inventory.ReservationEvents.StockReserved;
import com.shopflow.order.LocalMariaDbConfiguration;
import com.shopflow.order.domain.Money;
import com.shopflow.order.domain.Order;
import com.shopflow.order.domain.OrderItem;
import com.shopflow.order.domain.ShippingInfo;
import com.shopflow.order.domain.port.Orders;

import tools.jackson.databind.json.JsonMapper;

/**
 * T08 phía order trên MariaDB và Kafka thật (8.4, 12): sự kiện của inventory gửi đúng hợp đồng 14.5 vào
 * {@code inventory.events}. Kiểm từng bước saga, bước bù (hoàn tiền COMMIT_FAILED, hủy đơn PAID) và
 * idempotency của consumer. Cuộc đua thanh toán ↔ hết hạn với inventory thật chạy ở T14 (E2E).
 */
@SpringBootTest(properties = {"spring.kafka.listener.auto-startup=true", "payment.fake.limit-vnd=1000000"})
@EmbeddedKafka(partitions = 1, bootstrapServersProperty = "spring.kafka.bootstrap-servers")
@Import(LocalMariaDbConfiguration.class)
class SagaIT {

    private static final Duration WAIT = Duration.ofSeconds(30);

    @Autowired KafkaTemplate<String, String> kafka;
    @Autowired JsonMapper json;
    @Autowired JdbcClient jdbc;
    @Autowired Orders orders;
    @Autowired ApplicationEventPublisher events;
    @Autowired TransactionTemplate tx;
    @Autowired PaymentService payments;
    @Autowired OrderLifecycleService lifecycle;

    @Test
    void reservedOnceEvenWhenEventIsDeliveredTwice() {
        Order order = place(100_000);
        UUID messageId = UUID.randomUUID();
        var reserved = new StockReserved(order.id(), UUID.randomUUID(), Instant.now().plusSeconds(900));
        send(messageId, StockReserved.TYPE, order.id(), reserved);
        send(messageId, StockReserved.TYPE, order.id(), reserved);
        UUID marker = send(UUID.randomUUID(), StockReserved.TYPE, order.id(), reserved);   // id mới, đơn đã RESERVED
        await().atMost(WAIT).until(() -> processed(marker));
        assertThat(status(order)).isEqualTo("RESERVED/-");
        assertThat(history(order)).containsExactly("PENDING", "RESERVED");
    }

    @Test
    void outOfStockCancelsWithoutRelease() {
        Order order = place(100_000);
        send(UUID.randomUUID(), StockReservationFailed.TYPE, order.id(),
                new StockReservationFailed(order.id(), List.of(new Shortage(UUID.randomUUID(), 1, 0))));
        await().atMost(WAIT).until(() -> status(order).equals("CANCELLED/OUT_OF_STOCK"));
        assertThat(outbox(order)).containsExactly("ReserveStock", "OrderCancelled");
    }

    @Test
    void fr08DeclinedKeepsReservedSixthAttemptIs422ThenSmallerOrderPays() {
        Order big = reserve(place(2_000_000), Instant.now().plusSeconds(900));
        Caller owner = new Caller(big.customerId(), false);
        for (int i = 0; i < 5; i++) {
            assertCode(() -> payments.pay(big.id(), owner), ErrorCode.PAYMENT_DECLINED);
            assertThat(status(big)).isEqualTo("RESERVED/-");
        }
        assertCode(() -> payments.pay(big.id(), owner), ErrorCode.PAYMENT_ATTEMPTS_EXCEEDED);

        Order small = reserve(place(500_000), Instant.now().plusSeconds(900));
        Caller smallOwner = new Caller(small.customerId(), false);
        assertCode(() -> payments.pay(small.id(), new Caller(UUID.randomUUID(), false)), ErrorCode.NOT_FOUND);
        assertThat(payments.pay(small.id(), smallOwner).status().name()).isEqualTo("PAID");
        assertCode(() -> payments.pay(small.id(), smallOwner), ErrorCode.ILLEGAL_STATE_TRANSITION);
        assertThat(paymentStatuses(small)).containsExactly("APPROVED");
        assertThat(outbox(small)).containsExactly("ReserveStock", "CommitReservation", "OrderPaid");

        Order expired = reserve(place(500_000), Instant.now().minusSeconds(1));
        assertCode(() -> payments.pay(expired.id(), new Caller(expired.customerId(), false)),
                ErrorCode.RESERVATION_EXPIRED);
    }

    @Test
    void commitFailedRefundsAndCancels() {
        Order order = paid(place(500_000));
        send(UUID.randomUUID(), ReservationCommitFailed.TYPE, order.id(),
                new ReservationCommitFailed(order.id(), "RESERVATION_RELEASED"));
        await().atMost(WAIT).until(() -> status(order).equals("CANCELLED/COMMIT_FAILED"));
        assertThat(paymentStatuses(order)).containsExactly("APPROVED", "REFUNDED");
        assertThat(outbox(order)).doesNotContain("ReleaseReservation").endsWith("OrderCancelled");
    }

    @Test
    void expiryReleaseCancelsReservedButNotPaid() {
        Order reserved = reserve(place(100_000), Instant.now().plusSeconds(900));
        Order paid = paid(place(100_000));
        send(UUID.randomUUID(), ReservationReleased.TYPE, reserved.id(),
                new ReservationReleased(reserved.id(), "RESERVATION_EXPIRED"));
        UUID marker = send(UUID.randomUUID(), ReservationReleased.TYPE, paid.id(),
                new ReservationReleased(paid.id(), "RESERVATION_EXPIRED"));
        await().atMost(WAIT).until(() -> processed(marker) && status(reserved).equals("CANCELLED/RESERVATION_EXPIRED"));
        assertThat(status(paid)).as("PAID chờ ReservationCommitFailed, inventory quyết định").isEqualTo("PAID/-");
    }

    @Test
    void fr09CancelPaidRefundsAndReleasesFr11ShipOnlyFromPaid() {
        Order order = paid(place(500_000));
        Caller owner = new Caller(order.customerId(), false);
        lifecycle.cancel(order.id(), owner, null);
        assertThat(status(order)).isEqualTo("CANCELLED/CUSTOMER_CANCELLED");
        assertThat(paymentStatuses(order)).containsExactly("APPROVED", "REFUNDED");
        assertThat(outbox(order)).endsWith("ReleaseReservation", "OrderCancelled");
        assertThat(jdbc.sql("SELECT JSON_EXTRACT(payload, '$.refunded') FROM outbox_events WHERE aggregate_id = :id "
                + "AND type = 'OrderCancelled'").param("id", order.id().toString()).query(String.class).single())
                .isEqualTo("true");
        assertCode(() -> lifecycle.ship(order.id()), ErrorCode.ILLEGAL_STATE_TRANSITION);

        Order shipped = paid(place(100_000));
        lifecycle.ship(shipped.id());
        assertCode(() -> lifecycle.cancel(shipped.id(), new Caller(shipped.customerId(), false), null),
                ErrorCode.ILLEGAL_STATE_TRANSITION);
        Order other = reserve(place(100_000), Instant.now().plusSeconds(900));
        assertCode(() -> lifecycle.cancel(other.id(), new Caller(UUID.randomUUID(), true), " "),
                ErrorCode.VALIDATION_FAILED);
        lifecycle.cancel(other.id(), new Caller(UUID.randomUUID(), true), "Khách gọi điện hủy");
        assertThat(status(other)).isEqualTo("CANCELLED/ADMIN_CANCELLED");
    }

    // ---------- helpers ----------

    private Order place(long unitPrice) {
        var created = Order.place(UUID.randomUUID(), UUID.randomUUID(),
                List.of(new OrderItem(UUID.randomUUID(), "SF-SAGA", "Áo", 1, Money.of(unitPrice))), Money.ZERO, null,
                UUID.randomUUID(), "h", new ShippingInfo("K", "0900000000", "1 Lê Lợi"), "vi", Instant.now());
        tx.executeWithoutResult(s -> {
            orders.insert(created.order());
            events.publishEvent(created);
        });
        return created.order();
    }

    private Order reserve(Order order, Instant expiresAt) {
        send(UUID.randomUUID(), StockReserved.TYPE, order.id(), new StockReserved(order.id(), UUID.randomUUID(), expiresAt));
        await().atMost(WAIT).until(() -> status(order).startsWith("RESERVED"));
        return order;
    }

    private Order paid(Order order) {
        reserve(order, Instant.now().plusSeconds(900));
        payments.pay(order.id(), new Caller(order.customerId(), false));
        return order;
    }

    private UUID send(UUID messageId, String type, UUID orderId, Object payload) {
        kafka.send(Topics.INVENTORY_EVENTS, orderId.toString(), MessageEnvelopes.write(messageId, type, Instant.now(),
                "saga-it", json.writeValueAsString(payload)));
        return messageId;
    }

    private boolean processed(UUID messageId) {
        return jdbc.sql("SELECT COUNT(*) FROM processed_messages WHERE message_id = :id")
                .param("id", messageId.toString()).query(Integer.class).single() == 1;
    }

    private String status(Order order) {
        return jdbc.sql("SELECT CONCAT(status, '/', COALESCE(cancel_reason, '-')) FROM orders WHERE id = :id")
                .param("id", order.id().toString()).query(String.class).single();
    }

    private List<String> history(Order order) {
        return jdbc.sql("SELECT to_status FROM order_status_history WHERE order_id = :id ORDER BY created_at, id")
                .param("id", order.id().toString()).query(String.class).list();
    }

    private List<String> outbox(Order order) {
        return jdbc.sql("SELECT type FROM outbox_events WHERE aggregate_id = :id ORDER BY created_at, id")
                .param("id", order.id().toString()).query(String.class).list();
    }

    private List<String> paymentStatuses(Order order) {
        return jdbc.sql("SELECT status FROM payments WHERE order_id = :id ORDER BY created_at, id")
                .param("id", order.id().toString()).query(String.class).list();
    }

    private static void assertCode(Runnable action, ErrorCode code) {
        assertThatThrownBy(action::run).isInstanceOf(DomainException.class)
                .extracting(e -> ((DomainException) e).code()).isEqualTo(code);
    }
}
