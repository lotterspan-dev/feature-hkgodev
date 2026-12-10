package com.shopflow.catalog.application;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.shopflow.common.audit.Audited;
import com.shopflow.catalog.domain.CatalogModels;
import com.shopflow.catalog.domain.CatalogModels.Translation;
import com.shopflow.catalog.domain.port.CatalogStore;
import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.DomainException.FieldViolation;
import com.shopflow.common.error.ErrorCode;
import com.shopflow.common.id.UuidV7;

import reactor.core.publisher.Mono;

/**
 * Quản trị catalog (FR-03, 6.2). Không xóa cứng: chỉ ẩn/hiện (BR-15, BR-16, BR-18). Sản phẩm mới ở trạng
 * thái ẩn; chỉ hiện được khi có ít nhất một biến thể active (PRODUCT_NOT_ACTIVATABLE). sku không đổi.
 */
@Service
public class CatalogAdminService {

    private final CatalogStore store;
    private final Clock clock;

    public CatalogAdminService(CatalogStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    @Audited(action = "CATEGORY_CREATE", resourceType = "CATEGORY", resourceId = "#result")
    public Mono<UUID> createCategory(UUID parentId, Map<String, String> names) {
        checkLocales(names.keySet(), true, "translations");
        UUID id = UuidV7.generate(clock);
        Mono<Void> parentCheck = parentId == null ? Mono.empty()
                : store.categoryExists(parentId).flatMap(found -> found ? Mono.<Void>empty()
                        : Mono.error(notFound("Category " + parentId)));
        return parentCheck.then(store.insertCategory(id, parentId, names)).onErrorMap(this::duplicate).thenReturn(id);
    }

    @Audited(action = "CATEGORY_UPDATE", resourceType = "CATEGORY")
    public Mono<Void> updateCategory(UUID id, Map<String, String> names, Boolean active) {
        if (names != null) {
            checkLocales(names.keySet(), false, "translations");
        }
        return store.updateCategory(id, names, active).onErrorMap(this::duplicate)
                .flatMap(found -> found ? Mono.<Void>empty() : Mono.error(notFound("Category " + id)));
    }

    @Audited(action = "PRODUCT_CREATE", resourceType = "PRODUCT", resourceId = "#result")
    public Mono<UUID> createProduct(UUID categoryId, String imageUrl, Map<String, Translation> translations) {
        checkLocales(translations.keySet(), true, "translations");
        UUID id = UuidV7.generate(clock);
        return store.categoryExists(categoryId)
                .flatMap(found -> found ? store.insertProduct(id, categoryId, imageUrl, translations, clock.instant())
                        : Mono.error(categoryInvalid()))
                .thenReturn(id);
    }

    @Audited(action = "PRODUCT_UPDATE", resourceType = "PRODUCT")
    public Mono<Void> updateProduct(UUID id, UUID categoryId, String imageUrl, Map<String, Translation> translations) {
        if (translations != null) {
            checkLocales(translations.keySet(), false, "translations");
        }
        Mono<Void> categoryCheck = categoryId == null ? Mono.empty()
                : store.categoryExists(categoryId).flatMap(f -> f ? Mono.<Void>empty() : Mono.error(categoryInvalid()));
        return categoryCheck.then(store.updateProduct(id, categoryId, imageUrl, translations, clock.instant()))
                .flatMap(found -> found ? Mono.<Void>empty() : Mono.error(notFound("Product " + id)));
    }

    /** Hiện sản phẩm cần ít nhất một biến thể active; ẩn thì luôn được và không đổi cờ của biến thể (BR-15). */
    @Audited(action = "PRODUCT_SET_ACTIVE", resourceType = "PRODUCT")
    public Mono<Void> setProductActive(UUID id, boolean active) {
        return store.productExists(id)
                .flatMap(found -> found ? Mono.just(true) : Mono.error(notFound("Product " + id)))
                .flatMap(x -> active ? store.countActiveVariants(id) : Mono.just(1L))
                .flatMap(variants -> variants == 0
                        ? Mono.error(new DomainException(ErrorCode.PRODUCT_NOT_ACTIVATABLE,
                                "Product " + id + " has no active variant"))
                        : store.setProductActive(id, active, clock.instant()).then());
    }

    @Audited(action = "VARIANT_CREATE", resourceType = "VARIANT", resourceId = "#result")
    public Mono<UUID> addVariant(UUID productId, String sku, Map<String, String> attributes, long priceVnd,
            String imageUrl) {
        UUID id = UuidV7.generate(clock);
        return store.productExists(productId)
                .flatMap(found -> found ? store.insertVariant(id, productId, sku, attributes, priceVnd, imageUrl, clock.instant())
                        : Mono.error(notFound("Product " + productId)))
                .onErrorMap(this::duplicate)
                .thenReturn(id);
    }

    /** Sửa thuộc tính, giá hoặc cờ active; trường null giữ nguyên. Đổi giá chỉ áp dụng cho đơn sau đó (BR-09). */
    @Audited(action = "VARIANT_UPDATE", resourceType = "VARIANT")
    public Mono<Void> updateVariant(UUID id, Map<String, String> attributes, String imageUrl, Long priceVnd,
            Boolean active) {
        return store.updateVariant(id, attributes, imageUrl, priceVnd, active, clock.instant())
                .flatMap(found -> found ? Mono.<Void>empty() : Mono.error(notFound("Variant " + id)));
    }

    /** Khóa ngôn ngữ chỉ vi, en; khi tạo thì bắt buộc có vi (BR-19, 6.6). */
    static void checkLocales(java.util.Set<String> locales, boolean creating, String field) {
        List<FieldViolation> violations = new ArrayList<>();
        if (!CatalogModels.LOCALES.containsAll(locales)) {
            violations.add(new FieldViolation(field, "validation.translations.locale"));
        }
        if (creating && !locales.contains(CatalogModels.DEFAULT_LOCALE)) {
            violations.add(new FieldViolation(field + ".vi", "validation.translations.viRequired"));
        }
        if (!violations.isEmpty()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Invalid translations", violations);
        }
    }

    private Throwable duplicate(Throwable e) {
        return e instanceof CatalogStore.DuplicateException
                ? new DomainException(ErrorCode.DUPLICATE_RESOURCE, e.getMessage()) : e;
    }

    private static DomainException notFound(String what) {
        return new DomainException(ErrorCode.NOT_FOUND, what + " not found");
    }

    private static DomainException categoryInvalid() {
        return new DomainException(ErrorCode.VALIDATION_FAILED, "Unknown category",
                List.of(new FieldViolation("categoryId", "validation.category.unknown")));
    }
}
