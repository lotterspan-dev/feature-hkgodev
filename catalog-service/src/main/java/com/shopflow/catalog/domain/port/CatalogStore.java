package com.shopflow.catalog.domain.port;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

import com.shopflow.catalog.domain.CatalogModels.CategoryView;
import com.shopflow.catalog.domain.CatalogModels.ProductDetail;
import com.shopflow.catalog.domain.CatalogModels.ProductSummary;
import com.shopflow.catalog.domain.CatalogModels.Translation;
import com.shopflow.catalog.domain.CatalogModels.VariantLookup;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Lưu trữ catalog, hoàn toàn non-blocking (R2DBC). Trùng sku hoặc tên danh mục báo bằng
 * {@link DuplicateException}.
 */
public interface CatalogStore {

    Flux<ProductSummary> products(UUID categoryId, String q, boolean includeInactive, String locale, int page, int size);

    Mono<Long> countProducts(UUID categoryId, String q, boolean includeInactive);

    /** Gồm mọi biến thể (cả đã ẩn); service lọc theo quyền. Không có thì rỗng. */
    Mono<ProductDetail> product(UUID id, String locale);

    Flux<VariantLookup> variants(Collection<UUID> ids, String locale);

    Flux<CategoryView> categories(String locale, boolean includeInactive);

    Mono<Void> insertCategory(UUID id, UUID parentId, Map<String, String> names);

    /** @return false khi không có danh mục */
    Mono<Boolean> updateCategory(UUID id, Map<String, String> names, Boolean active);

    Mono<Void> insertProduct(UUID id, UUID categoryId, String imageUrl, Map<String, Translation> translations,
            Instant now);

    /** {@code categoryId}, {@code imageUrl}, {@code translations} null thì giữ nguyên. */
    Mono<Boolean> updateProduct(UUID id, UUID categoryId, String imageUrl, Map<String, Translation> translations,
            Instant now);

    Mono<Boolean> productExists(UUID id);

    Mono<Boolean> categoryExists(UUID id);

    Mono<Long> countActiveVariants(UUID productId);

    Mono<Boolean> setProductActive(UUID id, boolean active, Instant now);

    Mono<Void> insertVariant(UUID id, UUID productId, String sku, Map<String, String> attributes, long priceVnd,
            String imageUrl, Instant now);

    /** Trường null thì giữ nguyên. @return false khi không có biến thể */
    Mono<Boolean> updateVariant(UUID id, Map<String, String> attributes, String imageUrl, Long priceVnd, Boolean active, Instant now);

    /**
     * Áp dụng StockLevelChanged trong một transaction: ghi processed_messages, rồi cập nhật stock_view chỉ khi
     * {@code version} lớn hơn bản đang lưu (8.3).
     *
     * @return true nếu stock_view thật sự đổi (để đẩy SSE)
     */
    Mono<Boolean> applyStockLevel(UUID messageId, UUID variantId, int available, long version, Instant now);

    final class DuplicateException extends RuntimeException {
        public DuplicateException(String what, Throwable cause) {
            super("Duplicate " + what, cause);
        }
    }
}
