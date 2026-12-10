package com.shopflow.order.domain.port;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

import com.shopflow.order.domain.Money;

/**
 * Tra giá và tên biến thể ở catalog (GET /variants?ids=, 6.2). Id không có trong kết quả là biến thể
 * không tồn tại (C12).
 *
 * @see com.shopflow.common.error.ErrorCode#DEPENDENCY_UNAVAILABLE catalog không phản hồi
 */
public interface CatalogClient {

    /** @param language {@code vi} hoặc {@code en}, chuyển tiếp thành Accept-Language (6.9) */
    Map<UUID, CatalogVariant> findVariants(Collection<UUID> ids, String language);

    /**
     * @param active      đã gộp cờ của biến thể và sản phẩm (BR-16)
     * @param productName tên theo ngôn ngữ yêu cầu, thiếu bản en thì là bản vi (BR-19)
     */
    record CatalogVariant(UUID variantId, String sku, Money price, boolean active, String productName) {
    }
}
