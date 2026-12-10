package com.shopflow.order.application;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import com.shopflow.common.audit.Audited;
import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;
import com.shopflow.common.id.UuidV7;
import com.shopflow.order.domain.Order;
import com.shopflow.order.domain.Payment;
import com.shopflow.order.domain.PaymentResult;
import com.shopflow.order.domain.port.Orders;
import com.shopflow.order.domain.port.PaymentGateway;
import com.shopflow.order.domain.port.Payments;

/**
 * Thanh toán (FR-08, BR-05, 7.1 pha 3). Dòng đơn bị khóa ({@code FOR UPDATE}) suốt lần thanh toán, nên hai
 * lần bấm cùng lúc không thu tiền hai lần; UNIQUE ở DB là lớp chặn cuối (8.3).
 */
@Service
public class PaymentService {

    static final int MAX_DECLINES = 5;

    private final Orders orders;
    private final Payments payments;
    private final PaymentGateway gateway;
    private final ApplicationEventPublisher events;
    private final TransactionOperations transactions;
    private final Clock clock;

    public PaymentService(Orders orders, Payments payments, PaymentGateway gateway, ApplicationEventPublisher events,
            TransactionOperations transactions, Clock clock) {
        this.orders = orders;
        this.payments = payments;
        this.gateway = gateway;
        this.events = events;
        this.transactions = transactions;
        this.clock = clock;
    }

    /**
     * Chấp nhận: đơn sang PAID, listener ghi CommitReservation và OrderPaid. Từ chối: lưu dòng DECLINED,
     * đơn vẫn RESERVED, rồi ném PAYMENT_DECLINED (402) sau khi commit.
     *
     * @throws DomainException NOT_FOUND, ILLEGAL_STATE_TRANSITION, RESERVATION_EXPIRED, PAYMENT_ATTEMPTS_EXCEEDED,
     *                         PAYMENT_DECLINED
     */
    @Audited(action = "ORDER_PAY", resourceType = "ORDER")
    public Order pay(UUID orderId, Caller caller) {
        PayOutcome outcome = transactions.execute(status -> {
            Order order = orders.lock(orderId).filter(o -> o.isOwnedBy(caller.id()))
                    .orElseThrow(() -> OrderQueryService.notFound(orderId));
            Instant now = clock.instant();
            order.checkPayable(now);
            long declines = payments.findByOrder(orderId).stream()
                    .filter(p -> p.status() == Payment.Status.DECLINED).count();
            if (declines >= MAX_DECLINES) {
                throw new DomainException(ErrorCode.PAYMENT_ATTEMPTS_EXCEEDED,
                        "Order " + orderId + " reached " + MAX_DECLINES + " declined payments");
            }
            return switch (gateway.charge(orderId, order.total())) {
                case PaymentResult.Approved approved -> {
                    payments.insert(new Payment(UuidV7.generate(clock), orderId, Payment.Status.APPROVED,
                            approved.transactionId(), order.total(), now));
                    var change = order.pay(now);
                    orders.update(change.order());
                    events.publishEvent(change);
                    yield new PayOutcome(change.order(), false);
                }
                case PaymentResult.Declined declined -> {
                    payments.insert(new Payment(UuidV7.generate(clock), orderId, Payment.Status.DECLINED,
                            declined.transactionId(), order.total(), now));
                    yield new PayOutcome(order, true);
                }
            };
        });
        if (outcome.declined()) {
            throw new DomainException(ErrorCode.PAYMENT_DECLINED, "Payment declined for order " + orderId);
        }
        return outcome.order();
    }

    private record PayOutcome(Order order, boolean declined) {
    }

    /**
     * Hoàn tiền giả lập nếu đơn đã thu tiền (8.4): thêm dòng REFUNDED cho giao dịch APPROVED. Gọi trong
     * transaction đang khóa đơn. Đã hoàn rồi thì không làm gì.
     *
     * @return true nếu đơn có giao dịch đã thu (và giờ đã hoàn)
     */
    boolean refundIfPaid(Order order, Instant now) {
        var history = payments.findByOrder(order.id());
        var approved = history.stream().filter(p -> p.status() == Payment.Status.APPROVED).findFirst();
        if (approved.isEmpty()) {
            return false;
        }
        boolean alreadyRefunded = history.stream().anyMatch(p -> p.status() == Payment.Status.REFUNDED);
        if (!alreadyRefunded) {
            String refundId = gateway.refund(order.id(), approved.get().transactionId(), approved.get().amount());
            payments.insert(new Payment(UuidV7.generate(clock), order.id(), Payment.Status.REFUNDED, refundId,
                    approved.get().amount(), now));
        }
        return true;
    }
}
