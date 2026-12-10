package com.shopflow.common.error;

import java.util.List;
import java.util.Objects;

/**
 * Lỗi nghiệp vụ mang {@link ErrorCode}; handler web đổi thành {@code application/problem+json}.
 *
 * <p>{@code getMessage()} chỉ dành cho log (tiếng Anh, có id để điều tra) và không được chứa
 * mật khẩu, token hay dữ liệu thanh toán. Chuỗi hiển thị cho người dùng lấy từ
 * {@code messages_*.properties} theo {@link ErrorCode#messageKey()}.
 */
public class DomainException extends RuntimeException {

    private final ErrorCode code;
    private final transient List<FieldViolation> violations;

    public DomainException(ErrorCode code, String logMessage) {
        this(code, logMessage, List.of());
    }

    public DomainException(ErrorCode code, String logMessage, List<FieldViolation> violations) {
        super(logMessage);
        this.code = Objects.requireNonNull(code, "code");
        this.violations = List.copyOf(violations);
    }

    public ErrorCode code() {
        return code;
    }

    /** Lỗi theo từng trường cho VALIDATION_FAILED do quy tắc nghiệp vụ phát hiện (không phải Bean Validation). */
    public List<FieldViolation> violations() {
        return violations;
    }

    /** @param messageKey khóa i18n, ví dụ {@code validation.newOnHand.belowReserved} */
    public record FieldViolation(String field, String messageKey) {
        public FieldViolation {
            Objects.requireNonNull(field, "field");
            Objects.requireNonNull(messageKey, "messageKey");
        }
    }
}
