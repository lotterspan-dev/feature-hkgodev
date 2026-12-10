package com.shopflow.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;

class InventoryItemTest {

    private final UUID id = UUID.randomUUID();

    @Test
    void availableIsOnHandMinusReserved() {
        assertThat(new InventoryItem(id, "SKU-1", 5, 3, 0).available()).isEqualTo(2);
    }

    @Test
    void rejectsBrokenInvariants() {
        assertThatIllegalArgumentException().isThrownBy(() -> new InventoryItem(id, "SKU-1", -1, 0, 0));
        assertThatIllegalArgumentException().isThrownBy(() -> new InventoryItem(id, "SKU-1", 5, -1, 0));
        assertThatIllegalArgumentException().isThrownBy(() -> new InventoryItem(id, "SKU-1", 5, 6, 0));
    }

    @Test
    void adjustmentBelowReservedIsRejected() {
        var item = new InventoryItem(id, "SKU-1", 15, 3, 1);

        assertThatThrownBy(() -> item.checkAdjustment(2))
                .isInstanceOfSatisfying(DomainException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                    assertThat(e.violations()).extracting(DomainException.FieldViolation::messageKey)
                            .containsExactly("validation.newOnHand.belowReserved");
                });
    }

    @Test
    void adjustmentEqualToReservedIsAllowed() {
        new InventoryItem(id, "SKU-1", 15, 3, 1).checkAdjustment(3);
    }

    @Test
    void negativeAdjustmentIsRejected() {
        assertThatThrownBy(() -> new InventoryItem(id, "SKU-1", 15, 0, 1).checkAdjustment(-1))
                .isInstanceOf(DomainException.class);
    }
}
