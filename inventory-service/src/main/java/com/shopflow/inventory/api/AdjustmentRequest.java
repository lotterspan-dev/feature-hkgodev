package com.shopflow.inventory.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Điều chỉnh tồn (6.3, 6.6): newOnHand >= 0, reason bắt buộc tối đa 200 ký tự. {@code version} là version
 * đọc từ GET /inventory/{variantId}; khác version hiện tại thì 409 VERSION_CONFLICT (FR-05).
 */
public record AdjustmentRequest(
        @NotNull(message = "{validation.newOnHand.required}")
        @Min(value = 0, message = "{validation.newOnHand.min}")
        Integer newOnHand,

        @NotBlank(message = "{validation.reason.required}")
        @Size(max = 200, message = "{validation.reason.size}")
        String reason,

        @NotNull(message = "{validation.version.required}")
        @Min(value = 0, message = "{validation.version.required}")
        Long version) {
}
