package com.shopflow.order.infrastructure.persistence;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

import com.shopflow.order.domain.Money;
import com.shopflow.order.domain.OrderItem;

/** Bảng {@code order_items}: bản chụp lúc tạo đơn, không sửa (BR-21). */
@Entity
@Immutable
@Table(name = "order_items")
@IdClass(OrderItemEntity.Key.class)
public class OrderItemEntity {

    @Id
    @Column(name = "order_id")
    private UUID orderId;

    @Id
    @Column(name = "variant_id")
    private UUID variantId;

    @Column(nullable = false, length = 40)
    private String sku;

    @Column(name = "product_name", nullable = false, length = 200)
    private String productName;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "unit_price_vnd", nullable = false)
    private long unitPriceVnd;

    protected OrderItemEntity() {
    }

    static OrderItemEntity from(UUID orderId, OrderItem item) {
        var e = new OrderItemEntity();
        e.orderId = orderId;
        e.variantId = item.variantId();
        e.sku = item.sku();
        e.productName = item.productName();
        e.quantity = item.quantity();
        e.unitPriceVnd = item.unitPrice().vnd();
        return e;
    }

    OrderItem toDomain() {
        return new OrderItem(variantId, sku, productName, quantity, Money.of(unitPriceVnd));
    }

    UUID getOrderId() {
        return orderId;
    }

    public static class Key implements Serializable {
        private UUID orderId;
        private UUID variantId;

        public Key() {
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(orderId, k.orderId) && Objects.equals(variantId, k.variantId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(orderId, variantId);
        }
    }
}
