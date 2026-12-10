package com.shopflow.catalog.api;

import java.util.Map;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.shopflow.catalog.domain.CatalogModels.Translation;

/** Request quản trị catalog (6.2) với quy tắc validate 6.6. Khóa translations chỉ gồm vi, en. */
public final class CatalogDtos {

    private CatalogDtos() {
    }

    /** Chỉ nhận http(s) hoặc đường dẫn tuyệt đối trên cùng site; chặn javascript:, data:. */
    static final String IMAGE_URL = "^(https?://|/)[^\\s<>\"']+$";

    public record CategoryName(
            @NotBlank(message = "{validation.name.required}") @Size(max = 100, message = "{validation.categoryName.size}")
            String name) {
    }

    public record CreateCategory(UUID parentId,
            @NotEmpty(message = "{validation.translations.viRequired}") Map<String, @Valid @NotNull CategoryName> translations) {
    }

    public record UpdateCategory(Map<String, @Valid @NotNull CategoryName> translations, Boolean active) {
    }

    public record ProductText(
            @NotBlank(message = "{validation.name.required}") @Size(max = 200, message = "{validation.productName.size}")
            String name,
            @Size(max = 2000, message = "{validation.description.size}") String description) {

        Translation toDomain() {
            return new Translation(name.strip(), description);
        }
    }

    public record CreateProduct(@NotNull(message = "{validation.category.unknown}") UUID categoryId,
            @Size(max = 500, message = "{validation.imageUrl.invalid}")
            @Pattern(regexp = IMAGE_URL, message = "{validation.imageUrl.invalid}") String imageUrl,
            @NotEmpty(message = "{validation.translations.viRequired}") Map<String, @Valid @NotNull ProductText> translations) {
    }

    public record UpdateProduct(UUID categoryId,
            @Size(max = 500, message = "{validation.imageUrl.invalid}")
            @Pattern(regexp = IMAGE_URL, message = "{validation.imageUrl.invalid}") String imageUrl,
            Map<String, @Valid @NotNull ProductText> translations) {
    }

    public record ActiveFlag(@NotNull(message = "{validation.active.required}") Boolean active) {
    }

    public record CreateVariant(
            @NotBlank(message = "{validation.sku.format}") @Pattern(regexp = "^[A-Z0-9-]{3,40}$", message = "{validation.sku.format}")
            String sku,
            @Size(max = 10, message = "{validation.attributes.size}")
            Map<@Size(max = 50, message = "{validation.attributes.size}") String,
                @NotNull @Size(max = 50, message = "{validation.attributes.size}") String> attributes,
            @NotNull(message = "{validation.price.range}") @Min(value = 0, message = "{validation.price.range}")
            @Max(value = 1_000_000_000, message = "{validation.price.range}") Long priceVnd,
            @Size(max = 500, message = "{validation.imageUrl.invalid}")
            @Pattern(regexp = IMAGE_URL, message = "{validation.imageUrl.invalid}") String imageUrl) {
    }

    public record UpdateVariant(
            @NotNull(message = "{validation.attributes.size}") @Size(max = 10, message = "{validation.attributes.size}")
            Map<@Size(max = 50, message = "{validation.attributes.size}") String,
                @NotNull @Size(max = 50, message = "{validation.attributes.size}") String> attributes,
            @Size(max = 500, message = "{validation.imageUrl.invalid}")
            @Pattern(regexp = IMAGE_URL, message = "{validation.imageUrl.invalid}") String imageUrl) {
    }

    public record PriceChange(@NotNull(message = "{validation.price.range}") @Min(value = 0, message = "{validation.price.range}")
            @Max(value = 1_000_000_000, message = "{validation.price.range}") Long priceVnd) {
    }

    public record Created(UUID id) {
    }
}
