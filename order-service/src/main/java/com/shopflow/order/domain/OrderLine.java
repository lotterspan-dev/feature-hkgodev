package com.shopflow.order.domain;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.DomainException.FieldViolation;
import com.shopflow.common.error.ErrorCode;

/** Một dòng khách gửi lên: chỉ biến thể và số lượng, không có giá (giá lấy từ catalog, BR-02). */
public record OrderLine(UUID variantId, int quantity) {

    public static final int MAX_LINES = 50;
    public static final int MAX_QUANTITY = 100;

    /** BR-01: 1 đến 50 dòng, số lượng 1 đến 100, không trùng biến thể. */
    public static void check(List<OrderLine> lines) {
        List<FieldViolation> violations = new ArrayList<>();
        if (lines == null || lines.isEmpty() || lines.size() > MAX_LINES) {
            violations.add(new FieldViolation("items", "validation.items.size"));
        } else {
            var seen = new HashSet<UUID>();
            for (int i = 0; i < lines.size(); i++) {
                OrderLine line = lines.get(i);
                if (line == null || line.variantId() == null) {
                    violations.add(new FieldViolation("items[" + i + "].variantId", "validation.variantId.required"));
                    continue;
                }
                if (line.quantity() < 1 || line.quantity() > MAX_QUANTITY) {
                    violations.add(new FieldViolation("items[" + i + "].quantity", "validation.quantity.range"));
                }
                if (!seen.add(line.variantId())) {
                    violations.add(new FieldViolation("items[" + i + "].variantId", "validation.items.duplicate"));
                }
            }
        }
        if (!violations.isEmpty()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Order lines violate BR-01", violations);
        }
    }
}
