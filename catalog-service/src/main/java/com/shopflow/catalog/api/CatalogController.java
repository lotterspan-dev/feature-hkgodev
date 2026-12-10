package com.shopflow.catalog.api;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.shopflow.catalog.application.CatalogQueryService;
import com.shopflow.catalog.application.StockStream;
import com.shopflow.catalog.domain.CatalogModels.CategoryView;
import com.shopflow.catalog.domain.CatalogModels.Page;
import com.shopflow.catalog.domain.CatalogModels.ProductDetail;
import com.shopflow.catalog.domain.CatalogModels.ProductSummary;
import com.shopflow.catalog.domain.CatalogModels.VariantLookup;
import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * API đọc công khai (6.2, FR-04, FR-13). Tên theo Accept-Language, thiếu bản en thì bản vi (BR-19).
 * {@code includeInactive=true} chỉ dành cho ADMIN.
 */
@RestController
public class CatalogController {

    static final int MAX_LOOKUP_IDS = 100;

    private final CatalogQueryService queries;
    private final StockStream stream;
    private final Duration heartbeat;

    public CatalogController(CatalogQueryService queries, StockStream stream,
            @Value("${catalog.sse.heartbeat:15s}") Duration heartbeat) {
        this.queries = queries;
        this.stream = stream;
        this.heartbeat = heartbeat;
    }

    @GetMapping("/products")
    public Mono<Page<ProductSummary>> products(@RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(defaultValue = "false") boolean includeInactive,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size, Locale locale) {
        return requireAdminIf(includeInactive)
                .then(queries.products(categoryId, q, includeInactive, language(locale), page, size));
    }

    @GetMapping("/products/{id}")
    public Mono<ProductDetail> product(@PathVariable UUID id, @RequestParam(defaultValue = "false") boolean includeInactive,
            Locale locale) {
        return requireAdminIf(includeInactive).then(queries.product(id, language(locale), includeInactive));
    }

    /** Hợp đồng với order-service: mỗi phần tử variantId, sku, priceVnd, active, productName; có Content-Language. */
    @GetMapping("/variants")
    public Mono<ResponseEntity<List<VariantLookup>>> variants(@RequestParam String ids, Locale locale) {
        List<UUID> parsed;
        try {
            parsed = Arrays.stream(ids.split(",")).map(String::strip).filter(s -> !s.isEmpty()).distinct()
                    .map(UUID::fromString).toList();
        } catch (IllegalArgumentException e) {
            return Mono.error(new DomainException(ErrorCode.VALIDATION_FAILED, "Bad variant id list",
                    List.of(new DomainException.FieldViolation("ids", "validation.type.mismatch"))));
        }
        if (parsed.size() > MAX_LOOKUP_IDS) {
            return Mono.error(new DomainException(ErrorCode.VALIDATION_FAILED, "Too many ids",
                    List.of(new DomainException.FieldViolation("ids", "validation.ids.size"))));
        }
        String language = language(locale);
        return queries.variants(parsed, language).collectList()
                .map(list -> ResponseEntity.ok().header(HttpHeaders.CONTENT_LANGUAGE, language).body(list));
    }

    @GetMapping("/categories")
    public Mono<List<CategoryView>> categories(@RequestParam(defaultValue = "false") boolean includeInactive,
            Locale locale) {
        return requireAdminIf(includeInactive).then(queries.categories(language(locale), includeInactive).collectList());
    }

    /** SSE {variantId, available}; heartbeat dạng comment mỗi 15 s để proxy không cắt kết nối. */
    @GetMapping(path = "/stock/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<Map<String, Object>>> stockStream() {
        Flux<ServerSentEvent<Map<String, Object>>> updates = stream.updates()
                .map(u -> ServerSentEvent.<Map<String, Object>>builder()
                        .event("stock")
                        .data(Map.of("variantId", u.variantId(), "available", u.available()))
                        .build());
        Flux<ServerSentEvent<Map<String, Object>>> beats = Flux.interval(heartbeat)
                .map(i -> ServerSentEvent.<Map<String, Object>>builder().comment("heartbeat").build());
        return Flux.merge(updates, beats);
    }

    static String language(Locale locale) {
        return locale != null && "en".equals(locale.getLanguage()) ? "en" : "vi";
    }

    private static Mono<Void> requireAdminIf(boolean includeInactive) {
        if (!includeInactive) {
            return Mono.empty();
        }
        return ReactiveSecurityContextHolder.getContext()
                .map(c -> c.getAuthentication() != null && c.getAuthentication().getAuthorities().stream()
                        .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority())))
                .defaultIfEmpty(false)
                .flatMap(admin -> admin ? Mono.<Void>empty()
                        : Mono.error(new DomainException(ErrorCode.ACCESS_DENIED, "includeInactive requires ADMIN")));
    }
}
