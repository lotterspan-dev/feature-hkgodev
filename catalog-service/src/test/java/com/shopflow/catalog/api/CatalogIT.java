package com.shopflow.catalog.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.springSecurity;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.reactive.server.WebTestClient;

import com.shopflow.catalog.LocalMariaDbConfiguration;
import com.shopflow.catalog.application.StockViewProjector;
import com.shopflow.common.messaging.MessageEnvelopes;
import com.shopflow.contracts.inventory.StockLevelChanged;

/**
 * Tiêu chí cốt lõi T09: hợp đồng /variants cho order-service, fallback ngôn ngữ (BR-19), không hiển thị
 * sản phẩm chưa có biến thể (PRODUCT_NOT_ACTIVATABLE), SKU trùng (DUPLICATE_RESOURCE), quyền ghi chỉ ADMIN,
 * và chiếu tồn kho chỉ nhận version mới hơn (8.3).
 */
@SpringBootTest
@Import(LocalMariaDbConfiguration.class)
class CatalogIT {

    @Autowired
    private ApplicationContext context;
    @Autowired
    private StockViewProjector projector;
    @Autowired
    private DatabaseClient db;

    private WebTestClient client;
    private WebTestClient admin;
    private final UUID adminId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToApplicationContext(context).apply(springSecurity()).configureClient().build();
        admin = client.mutateWith(mockJwt().jwt(j -> j.subject(adminId.toString())).authorities(new SimpleGrantedAuthority("ROLE_ADMIN")));
    }

    @Test
    void adminBuildsProductAndOrderContractReturnsLocalizedSnapshot() {
        UUID category = created(admin.post().uri("/categories")
                .bodyValue(Map.of("translations", Map.of("vi", Map.of("name", "Áo " + UUID.randomUUID())))));
        UUID product = created(admin.post().uri("/products").bodyValue(Map.of("categoryId", category,
                "translations", Map.of("vi", Map.of("name", "Áo thun"), "en", Map.of("name", "T-shirt")))));

        // Chưa có biến thể đang bán → không bật hiển thị được.
        admin.patch().uri("/products/{id}/active", product).bodyValue(Map.of("active", true)).exchange()
                .expectStatus().isEqualTo(422).expectBody().jsonPath("$.code").isEqualTo("PRODUCT_NOT_ACTIVATABLE");

        String sku = "IT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID variant = created(admin.post().uri("/products/{id}/variants", product)
                .bodyValue(Map.of("sku", sku, "attributes", Map.of("size", "M"), "priceVnd", 150000)));
        admin.post().uri("/products/{id}/variants", product)
                .bodyValue(Map.of("sku", sku, "priceVnd", 1)).exchange()
                .expectStatus().isEqualTo(409).expectBody().jsonPath("$.code").isEqualTo("DUPLICATE_RESOURCE");
        admin.patch().uri("/products/{id}/active", product).bodyValue(Map.of("active", true)).exchange()
                .expectStatus().is2xxSuccessful();

        client.get().uri("/variants?ids={id}", variant).header(HttpHeaders.ACCEPT_LANGUAGE, "en").exchange()
                .expectStatus().isOk().expectHeader().valueEquals(HttpHeaders.CONTENT_LANGUAGE, "en")
                .expectBody()
                .jsonPath("$[0].variantId").isEqualTo(variant.toString())
                .jsonPath("$[0].sku").isEqualTo(sku)
                .jsonPath("$[0].priceVnd").isEqualTo(150000)
                .jsonPath("$[0].active").isEqualTo(true)
                .jsonPath("$[0].productName").isEqualTo("T-shirt");

        // Không có bản en cho tên mới → trả bản vi.
        admin.patch().uri("/products/{id}", product)
                .bodyValue(Map.of("translations", Map.of("vi", Map.of("name", "Áo thun cổ tròn")))).exchange()
                .expectStatus().is2xxSuccessful();
        client.get().uri("/products/{id}", product).header(HttpHeaders.ACCEPT_LANGUAGE, "fr").exchange()
                .expectStatus().isOk().expectBody().jsonPath("$.name").isEqualTo("Áo thun cổ tròn");

        // FR-15 reactive: lần bật thất bại (422) và SKU trùng (409) không để lại dòng audit; thành công đúng 1 dòng.
        assertThat(audit("PRODUCT_SET_ACTIVE", product)).isEqualTo(1);
        assertThat(audit("PRODUCT_CREATE", product)).isEqualTo(1);
        assertThat(audit("VARIANT_CREATE", variant)).isEqualTo(1);
        assertThat(db.sql("SELECT COUNT(*) FROM audit_events WHERE action = 'VARIANT_CREATE' AND actor_id = :a")
                .bind("a", adminId.toString()).map(row -> row.get(0, Long.class)).one().block()).isEqualTo(1L);
        admin.get().uri("/admin/audit?actorId={a}&action=PRODUCT_UPDATE", adminId).exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.content[0].resourceId").isEqualTo(product.toString());
        client.get().uri("/admin/audit").exchange().expectStatus().isUnauthorized();
    }

    @Test
    void writesNeedAdminAndValidationIsProblemJson() {
        client.post().uri("/categories").bodyValue(Map.of("translations", Map.of("vi", Map.of("name", "X"))))
                .exchange().expectStatus().isUnauthorized();
        client.mutateWith(mockJwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                .post().uri("/categories").bodyValue(Map.of("translations", Map.of("vi", Map.of("name", "X"))))
                .exchange().expectStatus().isForbidden();
        client.get().uri("/products?includeInactive=true").exchange()
                .expectStatus().isForbidden().expectBody().jsonPath("$.code").isEqualTo("ACCESS_DENIED");
        // hồi quy T18: không có filter nào thì SQL từng ra "1 = 1ORDER BY" (lỗi 500 ở màn admin sản phẩm)
        admin.get().uri("/products?includeInactive=true").exchange()
                .expectStatus().isOk().expectBody().jsonPath("$.content").isArray();
        admin.post().uri("/products").bodyValue(Map.of("translations", Map.of())).exchange()
                .expectStatus().isBadRequest().expectBody()
                .jsonPath("$.code").isEqualTo("VALIDATION_FAILED")
                .jsonPath("$.correlationId").exists();
    }

    @Test
    void stockProjectionIgnoresOlderVersionsAndRedeliveries() {
        UUID variant = UUID.randomUUID();
        UUID first = UUID.randomUUID();
        assertThat(apply(first, variant, 10, 5)).isTrue();
        assertThat(apply(first, variant, 10, 5)).isFalse();          // gửi lại cùng messageId
        assertThat(apply(UUID.randomUUID(), variant, 3, 4)).isFalse(); // version cũ đến muộn
        assertThat(apply(UUID.randomUUID(), variant, 7, 6)).isTrue();
        assertThat(db.sql("SELECT available FROM stock_view WHERE variant_id = :v").bind("v", variant.toString())
                .map(r -> r.get(0, Integer.class)).one().block()).isEqualTo(7);
    }

    private long audit(String action, UUID resource) {
        return db.sql("SELECT COUNT(*) FROM audit_events WHERE action = :a AND resource_id = :r")
                .bind("a", action).bind("r", resource.toString()).map(row -> row.get(0, Long.class)).one().block();
    }

    private boolean apply(UUID messageId, UUID variant, int available, long version) {
        String json = MessageEnvelopes.write(messageId, StockLevelChanged.TYPE, Instant.now(), "it",
                "{\"variantId\":\"%s\",\"onHand\":%d,\"reserved\":0,\"available\":%d,\"version\":%d}"
                        .formatted(variant, available, available, version));
        return Boolean.TRUE.equals(projector.apply(MessageEnvelopes.read(json)).block());
    }

    private static UUID created(WebTestClient.RequestHeadersSpec<?> request) {
        String id = request.exchange().expectStatus().isCreated().expectBody(Map.class).returnResult()
                .getResponseBody().get("id").toString();
        return UUID.fromString(id);
    }

}
