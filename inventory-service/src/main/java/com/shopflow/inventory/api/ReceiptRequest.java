package com.shopflow.inventory.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Nhập kho (6.3, 6.6): quantity 1–100.000; sku 3–40 ký tự chữ hoa, số, gạch nối. */
public record ReceiptRequest(
        @NotNull(message = "{validation.quantity.required}")
        @Min(value = 1, message = "{validation.quantity.receipt.range}")
        @Max(value = 100_000, message = "{validation.quantity.receipt.range}")
        Integer quantity,

        @NotNull(message = "{validation.sku.required}")
        @Pattern(regexp = "[A-Z0-9-]{3,40}", message = "{validation.sku.format}")
        String sku) {
}
