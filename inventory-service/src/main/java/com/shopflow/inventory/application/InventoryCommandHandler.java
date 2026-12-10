package com.shopflow.inventory.application;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.shopflow.common.messaging.MessageEnvelopes.Incoming;
import com.shopflow.common.messaging.ProcessedMessages.AlreadyProcessedException;
import com.shopflow.contracts.inventory.ReservationCommands.CommitReservation;
import com.shopflow.contracts.inventory.ReservationCommands.ReleaseReservation;
import com.shopflow.contracts.inventory.ReservationCommands.ReserveStock;
import com.shopflow.inventory.domain.ReleaseReason;
import com.shopflow.inventory.domain.ReservationLine;

/**
 * Xử lý lệnh từ order (T07.3, 7.1–7.2). Mỗi lệnh chạy trong một transaction của {@link ReservationService}:
 * processed_messages, thay đổi tồn kho và sự kiện kết quả (outbox) cùng commit. Lệnh đã xử lý thì bỏ qua.
 */
@Service
public class InventoryCommandHandler {

    private static final Logger log = LoggerFactory.getLogger(InventoryCommandHandler.class);

    private final ReservationService reservations;
    private final Duration defaultTtl;

    public InventoryCommandHandler(ReservationService reservations,
            @Value("${reservation.ttl:15m}") Duration defaultTtl) {
        this.reservations = reservations;
        this.defaultTtl = defaultTtl;
    }

    public void handle(Incoming message) {
        try {
            switch (message.type()) {
                case ReserveStock.TYPE -> {
                    var command = message.payload(ReserveStock.class);
                    Duration ttl = command.ttlSeconds() > 0 ? Duration.ofSeconds(command.ttlSeconds()) : defaultTtl;
                    var result = reservations.reserve(command.orderId(), command.lines().stream()
                            .map(l -> new ReservationLine(l.variantId(), l.quantity())).toList(), ttl, message.messageId());
                    log.info("ReserveStock order={} result={}", command.orderId(), result.getClass().getSimpleName());
                }
                case CommitReservation.TYPE -> {
                    var command = message.payload(CommitReservation.class);
                    var result = reservations.commit(command.orderId(), message.messageId());
                    log.info("CommitReservation order={} result={}", command.orderId(), result.getClass().getSimpleName());
                }
                case ReleaseReservation.TYPE -> {
                    var command = message.payload(ReleaseReservation.class);
                    var result = reservations.release(command.orderId(), ReleaseReason.valueOf(command.reason()),
                            message.messageId());
                    log.info("ReleaseReservation order={} result={}", command.orderId(), result.getClass().getSimpleName());
                }
                default -> log.warn("Ignoring unknown command type {} ({})", message.type(), message.messageId());
            }
        } catch (AlreadyProcessedException e) {
            log.info("Skipping duplicate message {} ({})", message.messageId(), message.type());
        }
    }
}
