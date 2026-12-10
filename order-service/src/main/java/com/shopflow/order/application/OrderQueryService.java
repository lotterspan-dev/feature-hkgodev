package com.shopflow.order.application;

import java.util.UUID;

import org.springframework.stereotype.Service;

import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;
import com.shopflow.order.domain.Order;
import com.shopflow.order.domain.OrderStatus;
import com.shopflow.order.domain.PageResult;
import com.shopflow.order.domain.port.Orders;

/** Đọc đơn (6.4). Đơn không thuộc người gọi trả 404 như đơn không tồn tại, không 403 (9.1). */
@Service
public class OrderQueryService {

    private final Orders orders;

    public OrderQueryService(Orders orders) {
        this.orders = orders;
    }

    public Order get(UUID orderId, Caller caller) {
        return orders.find(orderId)
                .filter(o -> caller.admin() || o.isOwnedBy(caller.id()))
                .orElseThrow(() -> notFound(orderId));
    }

    public PageResult<Order> mine(Caller caller, int page, int size) {
        return orders.findByCustomer(caller.id(), page, size);
    }

    public PageResult<Order> all(OrderStatus status, int page, int size) {
        return orders.findAll(status, page, size);
    }

    static DomainException notFound(UUID orderId) {
        return new DomainException(ErrorCode.NOT_FOUND, "Order " + orderId + " not found for caller");
    }
}
