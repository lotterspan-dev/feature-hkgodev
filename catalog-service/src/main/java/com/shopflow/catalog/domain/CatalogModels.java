package com.shopflow.catalog.domain;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Mô hình đọc và ghi của catalog (4.2, 5.2). Tên và mô tả đã chọn theo ngôn ngữ yêu cầu, thiếu bản en thì
 * là bản vi (BR-19). Chỉ dữ liệu, không phụ thuộc framework.
 */
public final class CatalogModels {

    private CatalogModels() {
    }

    public static final List<String> LOCALES = List.of("vi", "en");
    public static final String DEFAULT_LOCALE = "vi";

    /** Bản dịch nhập từ admin; {@code description} có thể null. */
    public record Translation(String name, String description) {
    }

    /**
     * Một dòng danh sách sản phẩm.
     *
     * @param imageUrl     ảnh đại diện, null khi chưa có
     * @param available    tổng tồn khả dụng của các biến thể active (stock_view; chưa nhập kho tính 0, BR-17)
     * @param priceFromVnd giá thấp nhất trong các biến thể active; null khi chưa có biến thể active
     */
    public record ProductSummary(UUID id, UUID categoryId, String name, String imageUrl, boolean active,
            Long priceFromVnd, long available) {

        public boolean outOfStock() {
            return available <= 0;
        }
    }

    public record VariantView(UUID id, String sku, Map<String, String> attributes, String imageUrl,
            long priceVnd, boolean active, int available) {
    }

    public record ProductDetail(UUID id, UUID categoryId, String name, String description, String imageUrl, boolean active,
            Map<String, Translation> translations, List<VariantView> variants) {
    }

    /** Hợp đồng GET /variants?ids= với order-service (6.2): {@code active} đã gộp cờ biến thể và sản phẩm. */
    public record VariantLookup(UUID variantId, String sku, long priceVnd, boolean active, String productName) {
    }

    public record CategoryView(UUID id, UUID parentId, String name, boolean active, Map<String, String> names) {
    }

    /** Một thay đổi tồn kho đã áp dụng vào stock_view, đẩy ra SSE (7.4). */
    public record StockUpdate(UUID variantId, int available) {
    }

    public record Page<T>(List<T> content, int page, int size, long totalElements) {
    }
}
