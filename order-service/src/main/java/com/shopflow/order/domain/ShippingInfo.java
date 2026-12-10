package com.shopflow.order.domain;

import java.util.Objects;

/** Thông tin nhận hàng chụp vào đơn lúc tạo, không sửa được (BR-14). */
public record ShippingInfo(String name, String phone, String address) {

    public ShippingInfo {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(phone, "phone");
        Objects.requireNonNull(address, "address");
    }
}
