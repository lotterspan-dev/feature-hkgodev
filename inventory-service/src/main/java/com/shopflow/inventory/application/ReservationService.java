package com.shopflow.inventory.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import com.shopflow.common.id.UuidV7;
import com.shopflow.common.messaging.ProcessedMessages;
import com.shopflow.inventory.domain.CommitResult;
import com.shopflow.inventory.domain.InventoryItem;
import com.shopflow.inventory.domain.MovementType;
import com.shopflow.inventory.domain.ReleaseReason;
import com.shopflow.inventory.domain.ReleaseResult;
import com.shopflow.inventory.domain.ReserveResult;
import com.shopflow.inventory.domain.Reservation;
import com.shopflow.inventory.domain.ReservationLine;
import com.shopflow.inventory.domain.ReservationStatus;
import com.shopflow.inventory.domain.Shortage;
import com.shopflow.inventory.domain.StockMovement;
import com.shopflow.inventory.domain.port.InventoryEvents;
import com.shopflow.inventory.domain.port.InventoryItems;
import com.shopflow.inventory.domain.port.Reservations;
import com.shopflow.inventory.domain.port.StockMovements;
import com.shopflow.inventory.domain.port.StockReservationStrategy;

/**
 * Giữ, cam kết, nhả hàng (Detail Design 4.3, 7.1–7.3, 8.1). Không có API REST công khai: chỉ handler
 * lệnh Kafka (T07.3) và expireReservationsJob (T13.1) gọi vào đây.
 *
 * <p>Mỗi thao tác là <b>một</b> transaction cục bộ: thay đổi tồn kho, reservation, stock_movements và
 * outbox StockLevelChanged cùng commit hoặc cùng rollback. Transaction mở bằng {@link TransactionOperations}
 * (không dùng {@code @Transactional}) để {@link LockRetry} chạy lại được cả transaction khi deadlock.
 *
 * <p>Thứ tự khóa trên mọi đường: dòng reservation (nếu có) trước, rồi các dòng {@code inventory_items}
 * theo variant_id tăng dần ({@link Reservation#LOCK_ORDER}).
 */
@Service
public class ReservationService {

    private final TransactionOperations transactions;
    private final Reservations reservations;
    private final InventoryItems items;
    private final StockMovements movements;
    private final InventoryEvents events;
    private final StockReservationStrategy strategy;
    private final Clock clock;
    private final Duration defaultTtl;
    private final ProcessedMessages processed;

    public ReservationService(TransactionOperations transactions, Reservations reservations, InventoryItems items,
            StockMovements movements, InventoryEvents events, StockReservationStrategy strategy, Clock clock,
            @Value("${reservation.ttl:15m}") Duration defaultTtl, ProcessedMessages processed) {
        this.transactions = transactions;
        this.reservations = reservations;
        this.items = items;
        this.movements = movements;
        this.events = events;
        this.strategy = strategy;
        this.clock = clock;
        this.defaultTtl = defaultTtl;
        this.processed = processed;
    }

    public ReserveResult reserve(UUID orderId, List<ReservationLine> lines) {
        return reserve(orderId, lines, defaultTtl);
    }

    public ReserveResult reserve(UUID orderId, List<ReservationLine> lines, Duration ttl) {
        return reserve(orderId, lines, ttl, null);
    }

    /**
     * All-or-nothing (FR-07): mọi dòng đủ hàng thì giữ hết, chỉ cần một dòng thiếu thì không giữ dòng nào.
     * Gọi lại cùng {@code orderId} trả {@link ReserveResult.AlreadyReserved}, không giữ thêm (8.3).
     *
     * Phát StockReserved (cả khi đã giữ từ trước) hoặc StockReservationFailed trong transaction ghi kết quả.
     *
     * @param ttl       thời hạn giữ; {@code ReserveStock.ttlSeconds} (14.5) hoặc {@code reservation.ttl}
     * @param messageId id của lệnh Kafka, ghi processed_messages cùng transaction; null khi không qua Kafka
     * @throws ProcessedMessages.AlreadyProcessedException lệnh này đã được xử lý, không đổi gì
     */
    public ReserveResult reserve(UUID orderId, List<ReservationLine> lines, Duration ttl, UUID messageId) {
        List<ReservationLine> ordered = Reservation.sortedDistinct(lines);
        if (ttl.isNegative() || ttl.isZero()) {
            throw new IllegalArgumentException("ttl must be positive: " + ttl);
        }
        Attempt attempt;
        try {
            attempt = LockRetry.run("reserve " + orderId,
                    () -> transactions.execute(status -> {
                        markProcessed(messageId);
                        Attempt result = reserveOnce(orderId, ordered, ttl);
                        if (result instanceof Attempt.Short) {
                            status.setRollbackOnly();
                        }
                        return result;
                    }));
        } catch (Reservations.DuplicateReservationException e) {
            // Hai lệnh cùng đơn chạy song song: bên thua đã rollback toàn bộ, chỉ còn reservation của bên thắng.
            return new ReserveResult.AlreadyReserved(reservations.findByOrderId(orderId).orElseThrow(() -> e));
        }
        return switch (attempt) {
            case Attempt.Done done -> done.result();
            case Attempt.Short s -> {
                // Transaction giữ hàng đã rollback (kể cả processed_messages): ghi kết quả thất bại ở transaction mới.
                var rejected = new ReserveResult.Rejected(shortages(ordered, s.failedLine()));
                transactions.executeWithoutResult(status -> {
                    markProcessed(messageId);
                    events.stockReservationFailed(orderId, rejected.shortages());
                });
                yield rejected;
            }
        };
    }

    private Attempt reserveOnce(UUID orderId, List<ReservationLine> lines, Duration ttl) {
        var existing = reservations.findByOrderId(orderId);
        if (existing.isPresent()) {
            if (existing.get().status() == ReservationStatus.ACTIVE) {
                events.stockReserved(existing.get());   // lệnh gửi lại: báo lại kết quả, không giữ thêm
            }
            return new Attempt.Done(new ReserveResult.AlreadyReserved(existing.get()));
        }
        Instant now = clock.instant();
        for (ReservationLine line : lines) {
            if (!strategy.tryReserve(line.variantId(), line.quantity(), now)) {
                return new Attempt.Short(line);
            }
        }
        var reservation = new Reservation(UuidV7.generate(clock), orderId, ReservationStatus.ACTIVE, null,
                now.plus(ttl), now, lines);
        reservations.insert(reservation);
        for (ReservationLine line : lines) {
            movements.append(movement(line.variantId(), MovementType.RESERVE, line.quantity(), orderId.toString(), now));
            events.stockLevelChanged(current(line.variantId()));
        }
        events.stockReserved(reservation);
        return new Attempt.Done(new ReserveResult.Reserved(reservation));
    }

    /**
     * Đọc sau khi rollback, nên thấy số đã commit. Có thể khác lúc thất bại nếu giao dịch khác vừa đổi tồn;
     * dòng làm thất bại luôn có mặt để danh sách không bao giờ rỗng.
     */
    private List<Shortage> shortages(List<ReservationLine> lines, ReservationLine failed) {
        Map<UUID, InventoryItem> stock = items.findAll(lines.stream().map(ReservationLine::variantId).toList())
                .stream().collect(Collectors.toMap(InventoryItem::variantId, Function.identity()));
        var result = new ArrayList<Shortage>();
        for (ReservationLine line : lines) {
            InventoryItem item = stock.get(line.variantId());
            int available = item == null ? 0 : item.available();
            if (available < line.quantity() || line.equals(failed)) {
                result.add(new Shortage(line.variantId(), line.quantity(), available));
            }
        }
        return result;
    }

    /**
     * Sau thanh toán (7.1 pha 4): ACTIVE → COMMITTED, on_hand và reserved cùng giảm. Đã RELEASED (hết hạn
     * thắng cuộc đua) thì trả {@link CommitResult.AlreadyReleased} để order hoàn tiền (8.4).
     */
    public CommitResult commit(UUID orderId) {
        return commit(orderId, null);
    }

    /** Phát ReservationCommitted hoặc ReservationCommitFailed cùng transaction. */
    public CommitResult commit(UUID orderId, UUID messageId) {
        return LockRetry.run("commit " + orderId, () -> transactions.execute(status -> {
            markProcessed(messageId);
            var locked = reservations.lockByOrderId(orderId);
            if (locked.isEmpty()) {
                events.reservationCommitFailed(orderId, "RESERVATION_NOT_FOUND");
                return new CommitResult.NotFound();
            }
            Reservation r = locked.get();
            return switch (r.status()) {
                case COMMITTED -> {
                    events.reservationCommitted(orderId);
                    yield new CommitResult.AlreadyCommitted(r);
                }
                case RELEASED -> {
                    events.reservationCommitFailed(orderId, "RESERVATION_RELEASED");
                    yield new CommitResult.AlreadyReleased(r);
                }
                case ACTIVE -> {
                    Instant now = clock.instant();
                    for (ReservationLine line : r.lines()) {
                        requireUpdated(items.commit(line.variantId(), line.quantity(), now), "commit", r, line);
                        movements.append(movement(line.variantId(), MovementType.COMMIT, line.quantity(), orderId.toString(), now));
                        events.stockLevelChanged(current(line.variantId()));
                    }
                    reservations.updateStatus(r.id(), ReservationStatus.COMMITTED, null, now);
                    events.reservationCommitted(orderId);
                    yield new CommitResult.Committed(withStatus(r, ReservationStatus.COMMITTED, null));
                }
            };
        }));
    }

    /**
     * Nhả hàng theo trạng thái hiện tại (7.2, C5): ACTIVE → giảm reserved; COMMITTED → cộng lại on_hand
     * (movement ADJUST ghi lý do), không đụng reserved; RELEASED → bỏ qua. Riêng lý do RESERVATION_EXPIRED
     * chỉ nhả reservation ACTIVE (7.3): gặp COMMITTED trả {@link ReleaseResult.NotExpirable}.
     */
    public ReleaseResult release(UUID orderId, ReleaseReason reason) {
        return release(orderId, reason, null);
    }

    /** Phát ReservationReleased khi thật sự nhả (cùng transaction); bỏ qua thì không phát gì. */
    public ReleaseResult release(UUID orderId, ReleaseReason reason, UUID messageId) {
        return LockRetry.run("release " + orderId, () -> transactions.execute(status -> {
            markProcessed(messageId);
            var locked = reservations.lockByOrderId(orderId);
            if (locked.isEmpty()) {
                return new ReleaseResult.NotFound();
            }
            Reservation r = locked.get();
            if (r.status() == ReservationStatus.RELEASED) {
                return new ReleaseResult.AlreadyReleased(r);
            }
            if (r.status() == ReservationStatus.COMMITTED && reason == ReleaseReason.RESERVATION_EXPIRED) {
                return new ReleaseResult.NotExpirable(r);
            }
            Instant now = clock.instant();
            for (ReservationLine line : r.lines()) {
                if (r.status() == ReservationStatus.ACTIVE) {
                    requireUpdated(items.releaseReserved(line.variantId(), line.quantity(), now), "release", r, line);
                    movements.append(movement(line.variantId(), MovementType.RELEASE, line.quantity(), orderId.toString(), now));
                } else {
                    requireUpdated(items.restoreOnHand(line.variantId(), line.quantity(), now), "restore", r, line);
                    movements.append(movement(line.variantId(), MovementType.ADJUST, line.quantity(),
                            reason.name() + " order " + orderId, now));
                }
                events.stockLevelChanged(current(line.variantId()));
            }
            reservations.updateStatus(r.id(), ReservationStatus.RELEASED, reason, now);
            events.reservationReleased(orderId, reason);
            return new ReleaseResult.Released(withStatus(r, ReservationStatus.RELEASED, reason), r.status());
        }));
    }

    private void markProcessed(UUID messageId) {
        if (messageId != null && !processed.markProcessed(messageId)) {
            throw new ProcessedMessages.AlreadyProcessedException(messageId);
        }
    }

    private InventoryItem current(UUID variantId) {
        return items.find(variantId)
                .orElseThrow(() -> new IllegalStateException("inventory item vanished: " + variantId));
    }

    private StockMovement movement(UUID variantId, MovementType type, int quantity, String ref, Instant now) {
        return new StockMovement(UuidV7.generate(clock), variantId, type, quantity, ref, now);
    }

    /** 0 dòng bị ảnh hưởng ở đây nghĩa là dữ liệu đã hỏng: rollback thay vì ghi trạng thái sai. */
    private static void requireUpdated(boolean updated, String step, Reservation r, ReservationLine line) {
        if (!updated) {
            throw new IllegalStateException(step + " found no matching stock for reservation " + r.id()
                    + ", variant " + line.variantId() + ", quantity " + line.quantity());
        }
    }

    private static Reservation withStatus(Reservation r, ReservationStatus status, ReleaseReason reason) {
        return new Reservation(r.id(), r.orderId(), status, reason, r.expiresAt(), r.createdAt(), r.lines());
    }

    private sealed interface Attempt {
        record Done(ReserveResult result) implements Attempt {
        }

        record Short(ReservationLine failedLine) implements Attempt {
        }
    }
}
