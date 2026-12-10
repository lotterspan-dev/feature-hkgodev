package com.shopflow.order.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.shopflow.order.domain.Order;
import com.shopflow.order.domain.PageResult;

/** Request và response của API đơn hàng (6.4, quy tắc validate 6.6). Client không gửi giá. */
public final class OrderDtos {

    private OrderDtos() {
    }

    public record CreateOrderRequest(
            @NotEmpty(message = "{validation.items.size}") @Size(max = 50, message = "{validation.items.size}")
            List<@Valid @NotNull(message = "{validation.items.size}") Item> items,
            @Pattern(regexp = "^[A-Za-z0-9]{1,20}$", message = "{validation.promoCode.format}") String promoCode,
            @NotBlank(message = "{validation.shippingName.required}")
            @Size(max = 100, message = "{validation.shippingName.size}") String shippingName,
            @NotBlank(message = "{validation.shippingPhone.required}")
            @Pattern(regexp = "^\\+?[0-9]{9,15}$", message = "{validation.shippingPhone.format}") String shippingPhone,
            @NotBlank(message = "{validation.shippingAddress.required}")
            @Size(min = 5, max = 300, message = "{validation.shippingAddress.size}") String shippingAddress) {
    }

    public record Item(
            @NotNull(message = "{validation.variantId.required}") UUID variantId,
            @NotNull(message = "{validation.quantity.range}") @Min(value = 1, message = "{validation.quantity.range}")
            @Max(value = 100, message = "{validation.quantity.range}") Integer quantity) {
    }

    public record CancelRequest(@Size(max = 200, message = "{validation.reason.size}") String reason) {
    }

    /** 202 của POST /orders. */
    public record OrderAccepted(UUID orderId, String status) {
    }

    public record OrderResponse(UUID id, String status, long subtotalVnd, long discountVnd, long totalVnd,
            String promoCode, String shippingName, String shippingPhone, String shippingAddress, String locale,
            Instant expiresAt, String cancelReason, Instant createdAt, Instant updatedAt, List<ItemResponse> items) {

        static OrderResponse of(Order o) {
            return new OrderResponse(o.id(), o.status().name(), o.subtotal().vnd(), o.discount().vnd(),
                    o.total().vnd(), o.promoCode(), o.shipping().name(), o.shipping().phone(), o.shipping().address(),
                    o.locale(), o.expiresAt(), o.cancelReason() == null ? null : o.cancelReason().name(),
                    o.createdAt(), o.updatedAt(),
                    o.items().stream().map(i -> new ItemResponse(i.variantId(), i.sku(), i.productName(),
                            i.quantity(), i.unitPrice().vnd(), i.lineTotal().vnd())).toList());
        }
    }

    public record ItemResponse(UUID variantId, String sku, String productName, int quantity, long unitPriceVnd,
            long lineTotalVnd) {
    }

    /** Phân trang (6.5): content, page, size, totalElements. */
    public record PageResponse<T>(List<T> content, int page, int size, long totalElements) {

        static PageResponse<OrderResponse> of(PageResult<Order> result) {
            return new PageResponse<>(result.content().stream().map(OrderResponse::of).toList(), result.page(),
                    result.size(), result.totalElements());
        }
    }
}
