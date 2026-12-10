package com.shopflow.order.api;

import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.shopflow.common.security.JwtSupport;
import com.shopflow.order.api.OrderDtos.CancelRequest;
import com.shopflow.order.api.OrderDtos.CreateOrderRequest;
import com.shopflow.order.api.OrderDtos.OrderAccepted;
import com.shopflow.order.api.OrderDtos.OrderResponse;
import com.shopflow.order.api.OrderDtos.PageResponse;
import com.shopflow.order.application.Caller;
import com.shopflow.order.application.CheckoutService;
import com.shopflow.order.application.CheckoutService.PlaceOrder;
import com.shopflow.order.application.OrderLifecycleService;
import com.shopflow.order.application.OrderQueryService;
import com.shopflow.order.application.PaymentService;
import com.shopflow.order.domain.OrderLine;
import com.shopflow.order.domain.OrderStatus;
import com.shopflow.order.domain.ShippingInfo;

/** API đơn hàng (6.4). Người gọi lấy từ JWT; đơn của người khác trả 404. */
@RestController
public class OrderController {

    private final CheckoutService checkout;
    private final OrderQueryService queries;
    private final PaymentService payments;
    private final OrderLifecycleService lifecycle;

    public OrderController(CheckoutService checkout, OrderQueryService queries, PaymentService payments,
            OrderLifecycleService lifecycle) {
        this.checkout = checkout;
        this.queries = queries;
        this.payments = payments;
        this.lifecycle = lifecycle;
    }

    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public OrderAccepted create(@AuthenticationPrincipal Jwt jwt, @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateOrderRequest request) {
        var placed = checkout.place(new PlaceOrder(Callers.of(jwt).id(), idempotencyKey,
                request.items().stream().map(i -> new OrderLine(i.variantId(), i.quantity())).toList(),
                request.promoCode(),
                new ShippingInfo(request.shippingName().strip(), request.shippingPhone(),
                        request.shippingAddress().strip()),
                LocaleContextHolder.getLocale().getLanguage()));
        return new OrderAccepted(placed.order().id(), placed.order().status().name());
    }

    @GetMapping("/orders/{id}")
    public OrderResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return OrderResponse.of(queries.get(id, Callers.of(jwt)));
    }

    /** 200 khi được chấp nhận; 402 bị từ chối (đơn vẫn RESERVED); 409 sai trạng thái hoặc quá hạn; 422 quá 5 lần. */
    @PostMapping("/orders/{id}/pay")
    public OrderResponse pay(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return OrderResponse.of(payments.pay(id, Callers.of(jwt)));
    }

    /** Body tùy chọn {@code {"reason": "..."}}; ADMIN hủy đơn của người khác thì bắt buộc. */
    @PostMapping("/orders/{id}/cancel")
    public OrderResponse cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @Valid @RequestBody(required = false) CancelRequest request) {
        return OrderResponse.of(lifecycle.cancel(id, Callers.of(jwt), request == null ? null : request.reason()));
    }

    @PostMapping("/orders/{id}/ship")
    public OrderResponse ship(@PathVariable UUID id) {
        return OrderResponse.of(lifecycle.ship(id));
    }

    @GetMapping("/orders")
    public PageResponse<OrderResponse> mine(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return PageResponse.of(queries.mine(Callers.of(jwt), page, size));
    }

    @GetMapping("/admin/orders")
    public PageResponse<OrderResponse> all(@RequestParam(required = false) OrderStatus status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return PageResponse.of(queries.all(status, page, size));
    }

    /** Người gọi từ JWT: {@code sub} và có vai trò ADMIN hay không. */
    static final class Callers {
        private Callers() {
        }

        static Caller of(Jwt jwt) {
            return new Caller(JwtSupport.userId(jwt), JwtSupport.isAdmin(jwt));
        }
    }
}
