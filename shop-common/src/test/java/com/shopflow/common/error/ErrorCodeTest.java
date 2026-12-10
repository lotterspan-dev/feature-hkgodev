package com.shopflow.common.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.util.List;

import org.junit.jupiter.api.Test;

/** Bảng mã lỗi phải khớp Detail Design 6.7: client dựa vào cặp (code, HTTP status). */
class ErrorCodeTest {

    @Test
    void httpStatusesMatchSection6_7() {
        assertThat(ErrorCode.VALIDATION_FAILED.httpStatus()).isEqualTo(400);
        assertThat(ErrorCode.UNAUTHENTICATED.httpStatus()).isEqualTo(401);
        assertThat(ErrorCode.ACCESS_DENIED.httpStatus()).isEqualTo(403);
        assertThat(ErrorCode.NOT_FOUND.httpStatus()).isEqualTo(404);
        assertThat(ErrorCode.VERSION_CONFLICT.httpStatus()).isEqualTo(409);
        assertThat(ErrorCode.PAYMENT_DECLINED.httpStatus()).isEqualTo(402);
        assertThat(ErrorCode.IDEMPOTENCY_KEY_CONFLICT.httpStatus()).isEqualTo(422);
        assertThat(ErrorCode.DEPENDENCY_UNAVAILABLE.httpStatus()).isEqualTo(503);
        assertThat(ErrorCode.INTERNAL_ERROR.httpStatus()).isEqualTo(500);
    }

    @Test
    void messageKeyFollowsI18nConvention() {
        assertThat(ErrorCode.VERSION_CONFLICT.messageKey()).isEqualTo("error.VERSION_CONFLICT");
    }

    @Test
    void domainExceptionKeepsCodeAndViolations() {
        var violation = new DomainException.FieldViolation("newOnHand", "validation.newOnHand.belowReserved");
        var ex = new DomainException(ErrorCode.VALIDATION_FAILED, "newOnHand 2 < reserved 3", List.of(violation));

        assertThat(ex.code()).isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThat(ex.violations()).containsExactly(violation);
        assertThat(ex.getMessage()).isEqualTo("newOnHand 2 < reserved 3");
        assertThatNullPointerException().isThrownBy(() -> new DomainException(null, "x"));
    }
}
