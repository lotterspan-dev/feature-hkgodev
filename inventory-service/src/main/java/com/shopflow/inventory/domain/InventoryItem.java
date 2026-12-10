package com.shopflow.inventory.domain;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;

/**
 * Tồn kho của một biến thể (Detail Design 4.3, 5.3). Bất biến giống CHECK ở DB:
 * {@code on_hand >= 0}, {@code 0 <= reserved <= on_hand}; {@code available = on_hand - reserved}.
 *
 * <p>Ảnh chụp bất biến: thay đổi trên đường nóng là UPDATE có điều kiện ở DB (8.1), không đi qua
 * object này; object chỉ dùng để đọc và kiểm quy tắc của đường lạnh (điều chỉnh tồn).
 */
public record InventoryItem(UUID variantId, String sku, int onHand, int reserved, long version) {

    public InventoryItem {
        Objects.requireNonNull(variantId, "variantId");
        Objects.requireNonNull(sku, "sku");
        if (onHand < 0 || reserved < 0 || reserved > onHand) {
            throw new IllegalArgumentException(
                    "Broken stock invariant for " + variantId + ": onHand=" + onHand + ", reserved=" + reserved);
        }
    }

    public int available() {
        return onHand - reserved;
    }

    /**
     * Kiểm điều chỉnh tồn (BR, mục 2.3 và 6.6): {@code newOnHand >= reserved} hiện tại, vì hàng đang giữ
     * cho đơn không được biến mất.
     */
    public void checkAdjustment(int newOnHand) {
        if (newOnHand < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "newOnHand " + newOnHand + " < 0",
                    List.of(new DomainException.FieldViolation("newOnHand", "validation.newOnHand.min")));
        }
        if (newOnHand < reserved) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "newOnHand " + newOnHand + " < reserved " + reserved + " for " + variantId,
                    List.of(new DomainException.FieldViolation("newOnHand", "validation.newOnHand.belowReserved")));
        }
    }
}
