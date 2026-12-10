package com.shopflow.catalog.api;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.shopflow.catalog.api.CatalogDtos.ActiveFlag;
import com.shopflow.catalog.api.CatalogDtos.CreateCategory;
import com.shopflow.catalog.api.CatalogDtos.CreateProduct;
import com.shopflow.catalog.api.CatalogDtos.CreateVariant;
import com.shopflow.catalog.api.CatalogDtos.Created;
import com.shopflow.catalog.api.CatalogDtos.PriceChange;
import com.shopflow.catalog.api.CatalogDtos.UpdateCategory;
import com.shopflow.catalog.api.CatalogDtos.UpdateProduct;
import com.shopflow.catalog.api.CatalogDtos.UpdateVariant;
import com.shopflow.catalog.application.CatalogAdminService;

import reactor.core.publisher.Mono;

/** API quản trị catalog (FR-03, 6.2), chỉ ADMIN (kiểm ở SecurityWebFilterChain). Không có DELETE. */
@RestController
public class CatalogAdminController {

    private final CatalogAdminService admin;

    public CatalogAdminController(CatalogAdminService admin) {
        this.admin = admin;
    }

    @PostMapping("/categories")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<Created> createCategory(@Valid @RequestBody CreateCategory body) {
        return admin.createCategory(body.parentId(), map(body.translations(), n -> n.name().strip())).map(Created::new);
    }

    @PatchMapping("/categories/{id}")
    public Mono<Void> updateCategory(@PathVariable UUID id, @Valid @RequestBody UpdateCategory body) {
        return admin.updateCategory(id, body.translations() == null ? null : map(body.translations(), n -> n.name().strip()),
                body.active());
    }

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<Created> createProduct(@Valid @RequestBody CreateProduct body) {
        return admin.createProduct(body.categoryId(), body.imageUrl(), map(body.translations(), CatalogDtos.ProductText::toDomain))
                .map(Created::new);
    }

    @PatchMapping("/products/{id}")
    public Mono<Void> updateProduct(@PathVariable UUID id, @Valid @RequestBody UpdateProduct body) {
        return admin.updateProduct(id, body.categoryId(), body.imageUrl(),
                body.translations() == null ? null : map(body.translations(), CatalogDtos.ProductText::toDomain));
    }

    @PatchMapping("/products/{id}/active")
    public Mono<Void> setProductActive(@PathVariable UUID id, @Valid @RequestBody ActiveFlag body) {
        return admin.setProductActive(id, body.active());
    }

    @PostMapping("/products/{id}/variants")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<Created> addVariant(@PathVariable UUID id, @Valid @RequestBody CreateVariant body) {
        return admin.addVariant(id, body.sku(), body.attributes() == null ? Map.of() : body.attributes(), body.priceVnd(),
                body.imageUrl())
                .map(Created::new);
    }

    /** Sửa thuộc tính (size, màu) và ảnh theo màu (imageUrl null = giữ nguyên); sku không đổi sau khi tạo. */
    @PatchMapping("/variants/{id}")
    public Mono<Void> updateVariant(@PathVariable UUID id, @Valid @RequestBody UpdateVariant body) {
        return admin.updateVariant(id, body.attributes(), body.imageUrl(), null, null);
    }

    @PatchMapping("/variants/{id}/price")
    public Mono<Void> changePrice(@PathVariable UUID id, @Valid @RequestBody PriceChange body) {
        return admin.updateVariant(id, null, null, body.priceVnd(), null);
    }

    @PatchMapping("/variants/{id}/active")
    public Mono<Void> setVariantActive(@PathVariable UUID id, @Valid @RequestBody ActiveFlag body) {
        return admin.updateVariant(id, null, null, null, body.active());
    }

    private static <T, R> Map<String, R> map(Map<String, T> source, Function<T, R> mapper) {
        var result = new LinkedHashMap<String, R>();
        source.forEach((k, v) -> result.put(k, mapper.apply(v)));
        return result;
    }
}
