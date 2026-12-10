package com.shopflow.order.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManagerFactory;

import org.hibernate.SessionFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import com.jayway.jsonpath.JsonPath;
import com.shopflow.order.LocalMariaDbConfiguration;
import com.shopflow.order.domain.Order;
import com.shopflow.order.domain.port.Orders;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * T05.3, T05.4, T06.3 trên MariaDB thật: FR-06, chụp tên theo ngôn ngữ (BR-21), idempotency (BR-13),
 * VARIANT_INACTIVE / DEPENDENCY_UNAVAILABLE, 404 đơn người khác, GET /orders không N+1 (P3), lịch sử và
 * outbox cùng transaction. Catalog giả lập bằng HTTP server của JDK theo hợp đồng 6.2.
 */
@SpringBootTest(properties = {"spring.jpa.properties.hibernate.generate_statistics=true",
        "catalog.client.connect-timeout=200ms", "catalog.client.read-timeout=500ms"})
@AutoConfigureMockMvc
@Import(LocalMariaDbConfiguration.class)
class CheckoutIT {

    /** Biến thể giả: tên en null nghĩa là chỉ có bản vi. */
    record StubVariant(String sku, long priceVnd, boolean active, String nameVi, String nameEn) {
    }

    static final Map<UUID, StubVariant> CATALOG = new ConcurrentHashMap<>();
    static final List<String> ACCEPT_LANGUAGES = new java.util.concurrent.CopyOnWriteArrayList<>();
    static volatile boolean catalogDown;
    static final HttpServer SERVER = startCatalog();

    static final UUID A = UUID.randomUUID();
    static final UUID B = UUID.randomUUID();

    @DynamicPropertySource
    static void catalogUrl(DynamicPropertyRegistry registry) {
        registry.add("catalog.client.base-url", () -> "http://localhost:" + SERVER.getAddress().getPort());
    }

    @AfterAll
    static void stopCatalog() {
        SERVER.stop(0);
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired EntityManagerFactory emf;
    @Autowired Orders orders;
    @Autowired ApplicationEventPublisher events;
    @Autowired TransactionTemplate tx;
    @Autowired jakarta.persistence.EntityManager em;

    @BeforeEach
    void resetCatalog() {
        catalogDown = false;
        ACCEPT_LANGUAGES.clear();
        CATALOG.put(A, new StubVariant("SF-A", 100_000, true, "Áo thun A", "T-shirt A"));
        CATALOG.put(B, new StubVariant("SF-B", 50_000, true, "Quần B", null));
    }

    @Test
    void fr06PriceSnapshotAndPendingWithReserveStockOutbox() throws Exception {
        UUID customer = UUID.randomUUID();
        UUID orderId = id(create(customer, UUID.randomUUID(), body(Map.of(A, 2)), null)
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("PENDING")));

        Map<String, Object> row = jdbc.sql("SELECT subtotal_vnd, total_vnd, status FROM orders WHERE id = :id")
                .param("id", orderId.toString()).query().singleRow();
        assertThat(row).containsEntry("subtotal_vnd", 200_000L).containsEntry("total_vnd", 200_000L);
        assertThat(count("order_status_history", orderId, "order_id")).isEqualTo(1);
        assertThat(jdbc.sql("SELECT type FROM outbox_events WHERE aggregate_id = :id").param("id", orderId.toString())
                .query(String.class).list()).containsExactly("ReserveStock");
    }

    @Test
    void br21NameSnapshotFollowsOrderLocale() throws Exception {
        UUID customer = UUID.randomUUID();
        UUID en = id(create(customer, UUID.randomUUID(), body(Map.of(A, 1, B, 1)), "en").andExpect(status().isAccepted()));
        assertThat(ACCEPT_LANGUAGES).last().isEqualTo("en");
        UUID vi = id(create(customer, UUID.randomUUID(), body(Map.of(A, 1)), null).andExpect(status().isAccepted()));
        assertThat(ACCEPT_LANGUAGES).last().isEqualTo("vi");

        CATALOG.put(A, new StubVariant("SF-A", 999_000, true, "Tên mới", "New name"));   // đổi sau khi đặt

        assertThat(locale(en)).isEqualTo("en");
        assertThat(names(en)).containsEntry(A, "T-shirt A").containsEntry(B, "Quần B");
        assertThat(locale(vi)).isEqualTo("vi");
        assertThat(names(vi)).containsEntry(A, "Áo thun A");
        mvc.perform(get("/orders/" + en).with(customer(customer)).header("Accept-Language", "vi"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.sku == 'SF-A')].productName").value("T-shirt A"))
                .andExpect(jsonPath("$.items[?(@.sku == 'SF-A')].unitPriceVnd").value(100_000));
    }

    @Test
    void br13SameKeySameBodyReturnsSameOrderDifferentBodyIs422() throws Exception {
        UUID customer = UUID.randomUUID();
        UUID key = UUID.randomUUID();
        UUID first = id(create(customer, key, body(Map.of(A, 1)), null).andExpect(status().isAccepted()));
        UUID again = id(create(customer, key, body(Map.of(A, 1)), null).andExpect(status().isAccepted()));
        assertThat(again).isEqualTo(first);
        create(customer, key, body(Map.of(A, 2)), null).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_CONFLICT"));
        assertThat(jdbc.sql("SELECT COUNT(*) FROM orders WHERE customer_id = :c").param("c", customer.toString())
                .query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void inactiveOrMissingVariantIs422AndCatalogDownIs503() throws Exception {
        UUID customer = UUID.randomUUID();
        CATALOG.put(B, new StubVariant("SF-B", 50_000, false, "Quần B", null));
        create(customer, UUID.randomUUID(), body(Map.of(B, 1)), null).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("VARIANT_INACTIVE"));
        create(customer, UUID.randomUUID(), body(Map.of(UUID.randomUUID(), 1)), null)
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("VARIANT_INACTIVE"));
        catalogDown = true;
        create(customer, UUID.randomUUID(), body(Map.of(A, 1)), null).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("DEPENDENCY_UNAVAILABLE"));
        assertThat(jdbc.sql("SELECT COUNT(*) FROM orders WHERE customer_id = :c").param("c", customer.toString())
                .query(Integer.class).single()).isZero();
    }

    @Test
    void otherCustomersOrderIs404() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID orderId = id(create(owner, UUID.randomUUID(), body(Map.of(A, 1)), null).andExpect(status().isAccepted()));
        mvc.perform(get("/orders/" + orderId).with(customer(owner))).andExpect(status().isOk());
        mvc.perform(get("/orders/" + orderId).with(customer(UUID.randomUUID())))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    /** P3: 50 đơn × 5 dòng, GET /orders chỉ 2 câu SQL (đơn, rồi dòng bằng IN). */
    @Test
    void listingFiftyOrdersRunsTwoStatements() throws Exception {
        UUID customer = UUID.randomUUID();
        for (int i = 0; i < 50; i++) {
            UUID orderId = UUID.randomUUID();
            jdbc.sql("""
                    INSERT INTO orders (id, customer_id, status, subtotal_vnd, discount_vnd, total_vnd, idempotency_key,
                        request_hash, shipping_name, shipping_phone, shipping_address, locale, created_at, updated_at)
                    VALUES (:id, :c, 'PENDING', 500, 0, 500, :k, REPEAT('h', 64), 'K', '0900000000', 'Addr 1', 'vi',
                        UTC_TIMESTAMP(6) - INTERVAL :i SECOND, UTC_TIMESTAMP(6))""")
                    .param("id", orderId.toString()).param("c", customer.toString())
                    .param("k", UUID.randomUUID().toString()).param("i", i).update();
            for (int line = 0; line < 5; line++) {
                jdbc.sql("""
                        INSERT INTO order_items (order_id, variant_id, sku, product_name, quantity, unit_price_vnd)
                        VALUES (:o, :v, 'SF-X', 'X', 1, 100)""")
                        .param("o", orderId.toString()).param("v", UUID.randomUUID().toString()).update();
            }
        }
        var stats = emf.unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        mvc.perform(get("/orders?page=0&size=100").with(customer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(50))
                .andExpect(jsonPath("$.content.length()").value(50))
                .andExpect(jsonPath("$.content[0].items.length()").value(5));
        assertThat(stats.getPrepareStatementCount()).isEqualTo(2);
    }

    /** T06.3: transaction rollback thì không còn dòng lịch sử hay outbox nào. */
    @Test
    void rollbackLeavesNoHistoryOrOutbox() {
        var created = Order.place(UUID.randomUUID(), UUID.randomUUID(),
                List.of(new com.shopflow.order.domain.OrderItem(A, "SF-A", "A", 1, com.shopflow.order.domain.Money.of(1))),
                com.shopflow.order.domain.Money.ZERO, null, UUID.randomUUID(), "h",
                new com.shopflow.order.domain.ShippingInfo("K", "0900000000", "Addr 1"), "vi", Instant.now());
        UUID orderId = created.order().id();
        tx.executeWithoutResult(status -> {
            orders.insert(created.order());
            events.publishEvent(created);
            em.flush();
            assertThat(count("order_status_history", orderId, "order_id")).isEqualTo(1);
            assertThat(count("outbox_events", orderId, "aggregate_id")).isEqualTo(1);
            status.setRollbackOnly();
        });
        assertThat(count("orders", orderId, "id")).isZero();
        assertThat(count("order_status_history", orderId, "order_id")).isZero();
        assertThat(count("outbox_events", orderId, "aggregate_id")).isZero();
    }

    @Test
    void fr15CheckoutAuditedOnceThroughProxyAndAuditApiIsAdminOnly() throws Exception {
        UUID customer = UUID.randomUUID();
        UUID key = UUID.randomUUID();
        UUID orderId = id(create(customer, key, body(Map.of(A, 1)), null).andExpect(status().isAccepted()));
        create(customer, key, body(Map.of(A, 1)), null).andExpect(status().isAccepted());       // replay: không ghi thêm
        CATALOG.put(B, new StubVariant("SF-B", 50_000, false, "Quần B", null));
        create(customer, UUID.randomUUID(), body(Map.of(B, 1)), null).andExpect(status().isUnprocessableContent());

        assertThat(jdbc.sql("SELECT actor_id FROM audit_events WHERE action = 'ORDER_CHECKOUT' AND resource_id = :id")
                .param("id", orderId.toString()).query(String.class).list()).containsExactly(customer.toString());
        assertThat(jdbc.sql("SELECT COUNT(*) FROM audit_events WHERE actor_id = :c").param("c", customer.toString())
                .query(Integer.class).single()).isEqualTo(1);

        var admin = jwt().authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN"));
        mvc.perform(get("/admin/audit").param("actorId", customer.toString()).with(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].resourceId").value(orderId.toString()))
                .andExpect(jsonPath("$.content[0].action").value("ORDER_CHECKOUT"));
        mvc.perform(get("/admin/audit").with(customer(customer))).andExpect(status().isForbidden());
        mvc.perform(get("/admin/audit").param("from", "2026-01-01T00:00:00Z").param("to", "2026-05-01T00:00:00Z")
                .with(admin)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void fr14DailySalesRerunDoesNotDoubleAndExcludesCancelledAfterPayment(@Autowired ReportService reports)
            throws Exception {
        var day = java.time.LocalDate.of(2026, 1, 15);
        UUID paid = id(create(UUID.randomUUID(), UUID.randomUUID(), body(Map.of(A, 2, B, 1)), null)
                .andExpect(status().isAccepted()));
        UUID cancelled = id(create(UUID.randomUUID(), UUID.randomUUID(), body(Map.of(A, 5)), null)
                .andExpect(status().isAccepted()));
        markPaid(paid, "2026-01-15 03:00:00", "PAID");               // 10:00 giờ Việt Nam ngày 15
        markPaid(cancelled, "2026-01-14 18:30:00", "CANCELLED");     // 01:30 ngày 15 giờ VN, sau đó bị hủy
        UUID lateNight = id(create(UUID.randomUUID(), UUID.randomUUID(), body(Map.of(A, 1)), null)
                .andExpect(status().isAccepted()));
        markPaid(lateNight, "2026-01-15 17:30:00", "SHIPPED");       // 00:30 ngày 16 giờ VN: không thuộc ngày 15

        assertThat(reports.runDailySales(day)).isEqualTo("COMPLETED");
        assertThat(reports.runDailySales(day)).isEqualTo("COMPLETED");

        assertThat(reports.dailySales(day, day)).extracting(r -> r.sku() + "=" + r.units() + "/" + r.revenueVnd())
                .containsExactly("SF-A=2/200000", "SF-B=1/50000");
        mvc.perform(get("/admin/reports/daily-sales").param("from", "2026-01-15").param("to", "2026-01-15")
                .with(customer(UUID.randomUUID()))).andExpect(status().isForbidden());
    }

    private void markPaid(UUID orderId, String paidAtUtc, String finalStatus) {
        jdbc.sql("UPDATE orders SET status = :s WHERE id = :id").param("s", finalStatus).param("id", orderId.toString())
                .update();
        jdbc.sql("""
                INSERT INTO order_status_history (id, order_id, from_status, to_status, reason, created_at)
                VALUES (:hid, :id, 'RESERVED', 'PAID', NULL, :at)""")
                .param("hid", UUID.randomUUID().toString()).param("id", orderId.toString()).param("at", paidAtUtc)
                .update();
    }

    // ---------- helpers ----------

    private ResultActions create(UUID customer, UUID key, String body, String language) throws Exception {
        MockHttpServletRequestBuilder request = post("/orders").with(customer(customer))
                .header("Idempotency-Key", key.toString())
                .contentType(MediaType.APPLICATION_JSON).content(body.getBytes(StandardCharsets.UTF_8));
        if (language != null) {
            request.header("Accept-Language", language);
        }
        return mvc.perform(request);
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor customer(UUID id) {
        return jwt().jwt(j -> j.subject(id.toString()).claim("roles", List.of("CUSTOMER")))
                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }

    private static String body(Map<UUID, Integer> lines) {
        String items = lines.entrySet().stream()
                .map(e -> "{\"variantId\":\"" + e.getKey() + "\",\"quantity\":" + e.getValue() + "}")
                .collect(Collectors.joining(","));
        return "{\"items\":[" + items + "],\"shippingName\":\"Nguyễn Văn A\",\"shippingPhone\":\"+84900000000\","
                + "\"shippingAddress\":\"1 Lê Lợi, Q1, TP.HCM\"}";
    }

    private static UUID id(ResultActions result) throws Exception {
        return UUID.fromString(JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.orderId"));
    }

    private String locale(UUID orderId) {
        return jdbc.sql("SELECT locale FROM orders WHERE id = :id").param("id", orderId.toString())
                .query(String.class).single();
    }

    private Map<UUID, String> names(UUID orderId) {
        return jdbc.sql("SELECT variant_id, product_name FROM order_items WHERE order_id = :id")
                .param("id", orderId.toString())
                .query((rs, n) -> Map.entry(UUID.fromString(rs.getString(1)), rs.getString(2))).list().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private int count(String table, UUID id, String column) {
        return jdbc.sql("SELECT COUNT(*) FROM " + table + " WHERE " + column + " = :id").param("id", id.toString())
                .query(Integer.class).single();
    }

    // ---------- catalog giả (6.2: GET /variants?ids=, tên theo Accept-Language, thiếu en thì vi) ----------

    private static HttpServer startCatalog() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/variants", CheckoutIT::variants);
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void variants(HttpExchange exchange) throws IOException {
        if (catalogDown) {
            exchange.sendResponseHeaders(503, -1);
            exchange.close();
            return;
        }
        String language = exchange.getRequestHeaders().getFirst("Accept-Language");
        ACCEPT_LANGUAGES.add(language);
        String query = exchange.getRequestURI().getQuery();
        String ids = query.substring(query.indexOf("ids=") + 4);
        String json = java.util.Arrays.stream(ids.split(","))
                .map(UUID::fromString)
                .filter(CATALOG::containsKey)
                .map(id -> {
                    StubVariant v = CATALOG.get(id);
                    String name = "en".equals(language) && v.nameEn() != null ? v.nameEn() : v.nameVi();
                    return "{\"variantId\":\"" + id + "\",\"sku\":\"" + v.sku() + "\",\"priceVnd\":" + v.priceVnd()
                            + ",\"active\":" + v.active() + ",\"productName\":\"" + name + "\",\"extra\":1}";
                })
                .collect(Collectors.joining(",", "[", "]"));
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
