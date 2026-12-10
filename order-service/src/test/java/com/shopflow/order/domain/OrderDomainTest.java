package com.shopflow.order.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;
import com.shopflow.order.infrastructure.payment.FakePaymentGateway;
import com.shopflow.order.infrastructure.payment.LoggingPaymentGateway;

/** T05.1, T05.2: máy trạng thái (4.4), Money không âm, BR-01, cổng thanh toán giả lập. */
class OrderDomainTest {

    private static final Instant NOW = Instant.parse("2026-12-08T03:00:00Z");
    private static final Set<String> LEGAL = Set.of("PENDING>RESERVED", "PENDING>CANCELLED", "RESERVED>PAID",
            "RESERVED>CANCELLED", "PAID>SHIPPED", "PAID>CANCELLED");

    static Stream<Arguments> allTransitions() {
        return EnumSet.allOf(OrderStatus.class).stream()
                .flatMap(from -> EnumSet.allOf(OrderStatus.class).stream().map(to -> Arguments.of(from, to)));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("allTransitions")
    void onlySixTransitionsAreLegal(OrderStatus from, OrderStatus to) {
        boolean legal = LEGAL.contains(from + ">" + to);
        assertThat(from.canMoveTo(to)).isEqualTo(legal);
        if (legal) {
            from.requireMoveTo(to);
        } else {
            assertThatThrownBy(() -> from.requireMoveTo(to)).isInstanceOf(DomainException.class)
                    .extracting(e -> ((DomainException) e).code()).isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);
        }
    }

    @Test
    void moneyNeverNegative() {
        assertThatThrownBy(() -> Money.of(100).minus(Money.of(101))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Money.of(-1)).isInstanceOf(IllegalArgumentException.class);
        assertThat(Money.of(1_000_000).percent(5)).isEqualTo(Money.of(50_000));
    }

    @Test
    void br01LinesQuantitiesAndDuplicates() {
        UUID a = UUID.randomUUID();
        OrderLine.check(List.of(new OrderLine(a, 1), new OrderLine(UUID.randomUUID(), 100)));
        assertViolation(List.of());
        assertViolation(IntStream.range(0, 51).mapToObj(i -> new OrderLine(UUID.randomUUID(), 1)).toList());
        assertViolation(List.of(new OrderLine(a, 0)));
        assertViolation(List.of(new OrderLine(a, 101)));
        assertViolation(List.of(new OrderLine(a, 1), new OrderLine(a, 2)));
    }

    @Test
    void paymentOnlyWhileReservedAndBeforeExpiry() {
        Order pending = place().order();
        assertCode(() -> pending.pay(NOW), ErrorCode.ILLEGAL_STATE_TRANSITION);
        Order reserved = pending.reserve(NOW.plusSeconds(900), NOW).order();
        assertThat(reserved.pay(NOW.plusSeconds(899)).order().status()).isEqualTo(OrderStatus.PAID);
        assertCode(() -> reserved.pay(NOW.plusSeconds(900)), ErrorCode.RESERVATION_EXPIRED);
        Order shipped = reserved.pay(NOW).order().ship(NOW).order();
        assertCode(() -> shipped.cancel(CancelReason.CUSTOMER_CANCELLED, null, NOW), ErrorCode.ILLEGAL_STATE_TRANSITION);
    }

    @Test
    void placeComputesTotalsAndCapsDiscount() {
        OrderStatusChanged created = place();
        assertThat(created.from()).isNull();
        assertThat(created.order().subtotal()).isEqualTo(Money.of(200_000));
        assertThat(created.order().total()).isEqualTo(Money.of(200_000));
        var items = List.of(new OrderItem(UUID.randomUUID(), "SKU-1", "A", 1, Money.of(100)));
        Order capped = Order.place(UUID.randomUUID(), UUID.randomUUID(), items, Money.of(500), null, UUID.randomUUID(),
                "h", shipping(), "vi", NOW).order();
        assertThat(capped.discount()).isEqualTo(Money.of(100));
        assertThat(capped.total()).isEqualTo(Money.ZERO);
    }

    static Stream<com.shopflow.order.domain.port.PaymentGateway> gateways() {
        var fake = new FakePaymentGateway(Money.of(30_000_000));
        return Stream.of(fake, new LoggingPaymentGateway(fake));
    }

    /** T05.2 + T06.2: cùng hợp đồng cho cổng gốc và decorator (Liskov). */
    @ParameterizedTest
    @MethodSource("gateways")
    void gatewayContractDeclinesAboveLimit(com.shopflow.order.domain.port.PaymentGateway gateway) {
        assertThat(gateway.charge(UUID.randomUUID(), Money.of(40_000_000))).isInstanceOf(PaymentResult.Declined.class);
        assertThat(gateway.charge(UUID.randomUUID(), Money.of(29_999_999))).isInstanceOf(PaymentResult.Approved.class);
    }

    static OrderStatusChanged place() {
        var items = new ArrayList<OrderItem>();
        items.add(new OrderItem(UUID.randomUUID(), "SKU-A", "Áo A", 2, Money.of(100_000)));
        return Order.place(UUID.randomUUID(), UUID.randomUUID(), items, Money.ZERO, null, UUID.randomUUID(), "h",
                shipping(), "vi", NOW);
    }

    private static ShippingInfo shipping() {
        return new ShippingInfo("Khách", "0900000000", "1 Lê Lợi");
    }

    private static void assertViolation(List<OrderLine> lines) {
        assertCode(() -> OrderLine.check(lines), ErrorCode.VALIDATION_FAILED);
    }

    private static void assertCode(Runnable action, ErrorCode code) {
        assertThatThrownBy(action::run).isInstanceOf(DomainException.class)
                .extracting(e -> ((DomainException) e).code()).isEqualTo(code);
    }
}
