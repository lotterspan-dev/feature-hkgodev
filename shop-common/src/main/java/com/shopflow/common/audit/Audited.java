package com.shopflow.common.audit;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Đánh dấu use case thay đổi dữ liệu cần ghi audit (11.1, FR-15). Đặt trên bean được gọi từ bên ngoài: proxy
 * AOP không bắt lời gọi trong cùng class.
 *
 * <p>{@link #resourceId()} là biểu thức SpEL trên tham số ({@code #p0}, {@code #orderId}) hoặc kết quả
 * ({@code #result.id()}). Không ghi tham số nào khác, nên mật khẩu, token, dữ liệu thanh toán không vào audit.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Audited {

    /** Tên hành động, ví dụ {@code ORDER_PAY}. */
    String action();

    /** Loại tài nguyên, ví dụ {@code ORDER}. */
    String resourceType();

    String resourceId() default "#p0";
}
