package com.shopflow.catalog.application;

import java.util.Collection;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.shopflow.catalog.domain.CatalogModels.CategoryView;
import com.shopflow.catalog.domain.CatalogModels.Page;
import com.shopflow.catalog.domain.CatalogModels.ProductDetail;
import com.shopflow.catalog.domain.CatalogModels.VariantLookup;
import com.shopflow.catalog.domain.port.CatalogStore;
import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Đọc catalog (6.2, FR-04). Công khai chỉ thấy sản phẩm và biến thể active; ADMIN xem được cả phần ẩn. */
@Service
public class CatalogQueryService {

    private final CatalogStore store;

    public CatalogQueryService(CatalogStore store) {
        this.store = store;
    }

    public Mono<Page<com.shopflow.catalog.domain.CatalogModels.ProductSummary>> products(UUID categoryId, String q,
            boolean includeInactive, String locale, int page, int size) {
        return Mono.zip(store.products(categoryId, q, includeInactive, locale, page, size).collectList(),
                        store.countProducts(categoryId, q, includeInactive))
                .map(t -> new Page<>(t.getT1(), page, size, t.getT2()));
    }

    public Mono<ProductDetail> product(UUID id, String locale, boolean includeInactive) {
        return store.product(id, locale)
                .filter(p -> includeInactive || p.active())
                .map(p -> includeInactive ? p : new ProductDetail(p.id(), p.categoryId(), p.name(), p.description(),
                        p.imageUrl(), p.active(), p.translations(), p.variants().stream().filter(v -> v.active()).toList()))
                .switchIfEmpty(Mono.error(() -> new DomainException(ErrorCode.NOT_FOUND, "Product " + id + " not found")));
    }

    /** Hợp đồng với order-service: id không tồn tại thì không có trong kết quả (C12). */
    public Flux<VariantLookup> variants(Collection<UUID> ids, String locale) {
        return store.variants(ids, locale);
    }

    public Flux<CategoryView> categories(String locale, boolean includeInactive) {
        return store.categories(locale, includeInactive);
    }
}
