package com.shopflow.order.domain.port;

import java.util.Optional;

import com.shopflow.order.domain.pricing.Promotion;

/** Bảng promotions. {@code code} đã viết hoa. */
public interface Promotions {

    Optional<Promotion> find(String code);
}
