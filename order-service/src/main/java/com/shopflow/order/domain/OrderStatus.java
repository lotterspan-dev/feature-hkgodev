package com.shopflow.order.domain;

import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;

/**
 * Trạng thái đơn, cũng là trạng thái saga (4.4, 8.4). Chỉ 6 chuyển hợp lệ:
 * PENDING→RESERVED/CANCELLED, RESERVED→PAID/CANCELLED, PAID→SHIPPED/CANCELLED.
 */
public enum OrderStatus {
    PENDING, RESERVED, PAID, SHIPPED, CANCELLED;

    public boolean canMoveTo(OrderStatus to) {
        return switch (this) {
            case PENDING -> to == RESERVED || to == CANCELLED;
            case RESERVED -> to == PAID || to == CANCELLED;
            case PAID -> to == SHIPPED || to == CANCELLED;
            case SHIPPED, CANCELLED -> false;
        };
    }

    /** @throws DomainException ILLEGAL_STATE_TRANSITION (409) */
    public void requireMoveTo(OrderStatus to) {
        if (!canMoveTo(to)) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Illegal order transition " + this + " -> " + to);
        }
    }
}
