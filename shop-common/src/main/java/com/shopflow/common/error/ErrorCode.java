package com.shopflow.common.error;

/**
 * Mã lỗi ổn định trả trong problem+json (Detail Design 6.7). Client xử lý theo {@code code},
 * không đọc {@code detail}. Thêm mã mới = thêm hằng số, không đổi tên hay đổi HTTP status mã cũ.
 *
 * <p>Thuần Java để tầng domain dùng được.
 */
public enum ErrorCode {
    VALIDATION_FAILED(400),
    UNAUTHENTICATED(401),
    ACCESS_DENIED(403),
    NOT_FOUND(404),
    EMAIL_ALREADY_EXISTS(409),
    ILLEGAL_STATE_TRANSITION(409),
    RESERVATION_EXPIRED(409),
    VERSION_CONFLICT(409),
    PAYMENT_DECLINED(402),
    PAYMENT_ATTEMPTS_EXCEEDED(422),
    PROMO_INVALID(422),
    VARIANT_INACTIVE(422),
    IDEMPOTENCY_KEY_CONFLICT(422),
    DEPENDENCY_UNAVAILABLE(503),
    INTERNAL_ERROR(500),
    PRODUCT_NOT_ACTIVATABLE(422),
    DUPLICATE_RESOURCE(409),
    LAST_ADMIN(409);

    private final int httpStatus;

    ErrorCode(int httpStatus) {
        this.httpStatus = httpStatus;
    }

    public int httpStatus() {
        return httpStatus;
    }

    /** Khóa i18n của thông báo, ví dụ {@code error.VERSION_CONFLICT} (CLAUDE.md, 6.9). */
    public String messageKey() {
        return "error." + name();
    }
}
