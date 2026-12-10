package com.shopflow.catalog.infrastructure.persistence;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.r2dbc.core.DatabaseClient.GenericExecuteSpec;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;

import com.shopflow.catalog.domain.CatalogModels.CategoryView;
import com.shopflow.catalog.domain.CatalogModels.ProductDetail;
import com.shopflow.catalog.domain.CatalogModels.ProductSummary;
import com.shopflow.catalog.domain.CatalogModels.Translation;
import com.shopflow.catalog.domain.CatalogModels.VariantLookup;
import com.shopflow.catalog.domain.CatalogModels.VariantView;
import com.shopflow.catalog.domain.port.CatalogStore;

import io.r2dbc.spi.Readable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link CatalogStore} bằng SQL viết tay qua {@link DatabaseClient} (R2DBC, không blocking). UUID gửi dạng
 * chữ; tên lấy bản theo ngôn ngữ yêu cầu, thiếu thì bản vi (JOIN hai lần, không N+1).
 */
@Repository
public class R2dbcCatalogStore implements CatalogStore {

    private static final TypeReference<Map<String, String>> ATTRIBUTES = new TypeReference<>() { };

    private final DatabaseClient db;
    private final TransactionalOperator tx;
    private final JsonMapper json;

    public R2dbcCatalogStore(DatabaseClient db, ReactiveTransactionManager transactions, JsonMapper json) {
        this.db = db;
        this.tx = TransactionalOperator.create(transactions);
        this.json = json;
    }

    // ---------- đọc ----------

    @Override
    public Flux<ProductSummary> products(UUID categoryId, String q, boolean includeInactive, String locale, int page, int size) {
        String sql = """
                SELECT p.id, p.category_id, p.image_url, p.active, COALESCE(tr.name, tv.name) AS name,
                       (SELECT MIN(v.price_vnd) FROM variants v WHERE v.product_id = p.id AND v.active) AS price_from,
                       (SELECT CAST(COALESCE(SUM(GREATEST(COALESCE(s.available, 0), 0)), 0) AS SIGNED)
                          FROM variants v LEFT JOIN stock_view s ON s.variant_id = v.id
                         WHERE v.product_id = p.id AND v.active) AS available
                FROM products p
                JOIN product_translations tv ON tv.product_id = p.id AND tv.locale = 'vi'
                LEFT JOIN product_translations tr ON tr.product_id = p.id AND tr.locale = :locale
                WHERE 1 = 1""" + filter(categoryId, q, includeInactive)
                // Chuỗi thường, không dùng text block: text block đóng cùng dòng bị cắt khoảng trắng đầu dòng,
                // ra "1 = 1ORDER BY" khi không có filter (includeInactive=true).
                + " ORDER BY p.created_at DESC, p.id LIMIT :size OFFSET :offset";
        GenericExecuteSpec spec = db.sql(sql).bind("locale", locale).bind("size", size).bind("offset", (long) page * size);
        spec = bindFilter(spec, categoryId, q);
        return spec.map(row -> new ProductSummary(uuid(row, "id"), uuid(row, "category_id"), row.get("name", String.class),
                        row.get("image_url", String.class), bool(row, "active"), row.get("price_from", Long.class), row.get("available", Long.class)))
                .all();
    }

    @Override
    public Mono<Long> countProducts(UUID categoryId, String q, boolean includeInactive) {
        GenericExecuteSpec spec = bindFilter(
                db.sql("SELECT COUNT(*) AS n FROM products p WHERE 1 = 1" + filter(categoryId, q, includeInactive)), categoryId, q);
        return spec.map(row -> row.get("n", Long.class)).one();
    }

    private static String filter(UUID categoryId, String q, boolean includeInactive) {
        return (includeInactive ? "" : " AND p.active") + (categoryId == null ? "" : " AND p.category_id = :categoryId")
                + (hasText(q) ? " AND EXISTS (SELECT 1 FROM product_translations s WHERE s.product_id = p.id"
                        + " AND s.name LIKE :q ESCAPE '!')" : "");
    }

    private static GenericExecuteSpec bindFilter(GenericExecuteSpec spec, UUID categoryId, String q) {
        if (categoryId != null) {
            spec = spec.bind("categoryId", categoryId.toString());
        }
        if (hasText(q)) {
            // Tìm theo tên ở mọi ngôn ngữ; thoát ký tự đại diện của LIKE để "50%" hay "_" không khớp bừa.
            spec = spec.bind("q", "%" + q.trim().replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%");
        }
        return spec;
    }

    private static boolean hasText(String q) {
        return q != null && !q.isBlank();
    }

    @Override
    public Mono<ProductDetail> product(UUID id, String locale) {
        Mono<Map<String, Object>> head = db.sql("SELECT id, category_id, image_url, active FROM products WHERE id = :id")
                .bind("id", id.toString())
                .map(row -> Map.<String, Object>of("categoryId", uuid(row, "category_id"), "active", bool(row, "active"),
                        "imageUrl", java.util.Optional.ofNullable(row.get("image_url", String.class))))
                .one();
        Mono<Map<String, Translation>> translations = db.sql(
                        "SELECT locale, name, description FROM product_translations WHERE product_id = :id")
                .bind("id", id.toString())
                .map(row -> Map.entry(row.get("locale", String.class),
                        new Translation(row.get("name", String.class), row.get("description", String.class))))
                .all().collectMap(Map.Entry::getKey, Map.Entry::getValue, LinkedHashMap::new);
        Mono<List<VariantView>> variants = db.sql("""
                        SELECT v.id, v.sku, v.attributes, v.image_url, v.price_vnd, v.active, COALESCE(s.available, 0) AS available
                        FROM variants v LEFT JOIN stock_view s ON s.variant_id = v.id
                        WHERE v.product_id = :id ORDER BY v.sku""")
                .bind("id", id.toString())
                .map(row -> new VariantView(uuid(row, "id"), row.get("sku", String.class),
                        attributes(row.get("attributes", String.class)), row.get("image_url", String.class), row.get("price_vnd", Long.class),
                        bool(row, "active"), Math.max(0, row.get("available", Integer.class))))
                .all().collectList();
        return head.flatMap(h -> Mono.zip(translations, variants).map(t -> {
            Translation chosen = t.getT1().getOrDefault(locale, t.getT1().get("vi"));
            return new ProductDetail(id, (UUID) h.get("categoryId"), chosen == null ? null : chosen.name(),
                    chosen == null ? null : chosen.description(),
                    ((java.util.Optional<?>) h.get("imageUrl")).map(Object::toString).orElse(null),
                    (Boolean) h.get("active"), t.getT1(), t.getT2());
        }));
    }

    @Override
    public Flux<VariantLookup> variants(Collection<UUID> ids, String locale) {
        if (ids.isEmpty()) {
            return Flux.empty();
        }
        return db.sql("""
                        SELECT v.id, v.sku, v.price_vnd, (v.active AND p.active) AS active,
                               COALESCE(tr.name, tv.name) AS name
                        FROM variants v
                        JOIN products p ON p.id = v.product_id
                        JOIN product_translations tv ON tv.product_id = p.id AND tv.locale = 'vi'
                        LEFT JOIN product_translations tr ON tr.product_id = p.id AND tr.locale = :locale
                        WHERE v.id IN (:ids)""")
                .bind("locale", locale)
                .bind("ids", ids.stream().map(UUID::toString).toList())
                .map(row -> new VariantLookup(uuid(row, "id"), row.get("sku", String.class), row.get("price_vnd", Long.class),
                        bool(row, "active"), row.get("name", String.class)))
                .all();
    }

    @Override
    public Flux<CategoryView> categories(String locale, boolean includeInactive) {
        return db.sql("""
                        SELECT c.id, c.parent_id, c.active, ct.locale, ct.name
                        FROM categories c JOIN category_translations ct ON ct.category_id = c.id
                        """ + (includeInactive ? "" : "WHERE c.active ") + "ORDER BY c.id, ct.locale")
                .map(row -> new Object[] {uuid(row, "id"), uuidOrNull(row, "parent_id"), bool(row, "active"),
                        row.get("locale", String.class), row.get("name", String.class)})
                .all()
                .bufferUntilChanged(r -> r[0])
                .map(rows -> {
                    var names = new LinkedHashMap<String, String>();
                    rows.forEach(r -> names.put((String) r[3], (String) r[4]));
                    Object[] first = rows.getFirst();
                    return new CategoryView((UUID) first[0], (UUID) first[1], names.getOrDefault(locale, names.get("vi")),
                            (Boolean) first[2], names);
                })
                .sort(java.util.Comparator.comparing(c -> c.name() == null ? "" : c.name()));
    }

    // ---------- ghi ----------

    @Override
    public Mono<Void> insertCategory(UUID id, UUID parentId, Map<String, String> names) {
        GenericExecuteSpec insert = db.sql("INSERT INTO categories (id, parent_id, active) VALUES (:id, :parent, TRUE)")
                .bind("id", id.toString());
        insert = parentId == null ? insert.bindNull("parent", String.class) : insert.bind("parent", parentId.toString());
        return insert.then().then(upsertCategoryNames(id, names)).as(tx::transactional)
                .onErrorMap(DataIntegrityViolationException.class, e -> new DuplicateException("category name", e));
    }

    @Override
    public Mono<Boolean> updateCategory(UUID id, Map<String, String> names, Boolean active) {
        Mono<Boolean> exists = categoryExists(id);
        Mono<Void> setActive = active == null ? Mono.empty()
                : db.sql("UPDATE categories SET active = :active WHERE id = :id").bind("active", active)
                        .bind("id", id.toString()).then();
        Mono<Void> rename = names == null ? Mono.empty() : upsertCategoryNames(id, names);
        return exists.flatMap(found -> found ? setActive.then(rename).thenReturn(true) : Mono.just(false))
                .as(tx::transactional)
                .onErrorMap(DataIntegrityViolationException.class, e -> new DuplicateException("category name", e));
    }

    private Mono<Void> upsertCategoryNames(UUID id, Map<String, String> names) {
        return Flux.fromIterable(names.entrySet())
                .concatMap(e -> db.sql("""
                                INSERT INTO category_translations (category_id, locale, name) VALUES (:id, :locale, :name)
                                ON DUPLICATE KEY UPDATE name = VALUES(name)""")
                        .bind("id", id.toString()).bind("locale", e.getKey()).bind("name", e.getValue()).then())
                .then();
    }

    @Override
    public Mono<Void> insertProduct(UUID id, UUID categoryId, String imageUrl, Map<String, Translation> translations,
            Instant now) {
        GenericExecuteSpec insert = db.sql("""
                        INSERT INTO products (id, category_id, image_url, active, created_at, updated_at)
                        VALUES (:id, :category, :image, FALSE, :now, :now)""")
                .bind("id", id.toString()).bind("category", categoryId.toString()).bind("now", utc(now));
        insert = imageUrl == null ? insert.bindNull("image", String.class) : insert.bind("image", imageUrl);
        return insert.then().then(upsertProductTranslations(id, translations))
                .as(tx::transactional);
    }

    @Override
    public Mono<Boolean> updateProduct(UUID id, UUID categoryId, String imageUrl,
            Map<String, Translation> translations, Instant now) {
        GenericExecuteSpec update = db.sql("UPDATE products SET updated_at = :now"
                        + (categoryId == null ? "" : ", category_id = :category")
                        + (imageUrl == null ? "" : ", image_url = :image") + " WHERE id = :id")
                .bind("now", utc(now)).bind("id", id.toString());
        if (categoryId != null) {
            update = update.bind("category", categoryId.toString());
        }
        if (imageUrl != null) {
            update = update.bind("image", imageUrl);
        }
        return update.fetch().rowsUpdated()
                .flatMap(n -> n == 0 ? Mono.just(false)
                        : (translations == null ? Mono.<Void>empty() : upsertProductTranslations(id, translations))
                                .thenReturn(true))
                .as(tx::transactional);
    }

    private Mono<Void> upsertProductTranslations(UUID id, Map<String, Translation> translations) {
        return Flux.fromIterable(translations.entrySet())
                .concatMap(e -> {
                    GenericExecuteSpec spec = db.sql("""
                                    INSERT INTO product_translations (product_id, locale, name, description)
                                    VALUES (:id, :locale, :name, :description)
                                    ON DUPLICATE KEY UPDATE name = VALUES(name), description = VALUES(description)""")
                            .bind("id", id.toString()).bind("locale", e.getKey()).bind("name", e.getValue().name());
                    spec = e.getValue().description() == null ? spec.bindNull("description", String.class)
                            : spec.bind("description", e.getValue().description());
                    return spec.then();
                })
                .then();
    }

    @Override
    public Mono<Boolean> productExists(UUID id) {
        return db.sql("SELECT COUNT(*) AS n FROM products WHERE id = :id").bind("id", id.toString())
                .map(row -> row.get("n", Long.class) > 0).one();
    }

    @Override
    public Mono<Boolean> categoryExists(UUID id) {
        return db.sql("SELECT COUNT(*) AS n FROM categories WHERE id = :id").bind("id", id.toString())
                .map(row -> row.get("n", Long.class) > 0).one();
    }

    @Override
    public Mono<Long> countActiveVariants(UUID productId) {
        return db.sql("SELECT COUNT(*) AS n FROM variants WHERE product_id = :id AND active").bind("id", productId.toString())
                .map(row -> row.get("n", Long.class)).one();
    }

    @Override
    public Mono<Boolean> setProductActive(UUID id, boolean active, Instant now) {
        return db.sql("UPDATE products SET active = :active, updated_at = :now WHERE id = :id")
                .bind("active", active).bind("now", utc(now)).bind("id", id.toString())
                .fetch().rowsUpdated().map(n -> n > 0);
    }

    @Override
    public Mono<Void> insertVariant(UUID id, UUID productId, String sku, Map<String, String> attributes, long priceVnd,
            String imageUrl, Instant now) {
        GenericExecuteSpec insert = db.sql("""
                        INSERT INTO variants (id, product_id, sku, attributes, image_url, price_vnd, active, created_at, updated_at)
                        VALUES (:id, :product, :sku, :attributes, :imageUrl, :price, TRUE, :now, :now)""")
                .bind("id", id.toString()).bind("product", productId.toString()).bind("sku", sku)
                .bind("attributes", json.writeValueAsString(attributes)).bind("price", priceVnd).bind("now", utc(now));
        insert = imageUrl == null ? insert.bindNull("imageUrl", String.class) : insert.bind("imageUrl", imageUrl);
        return insert
                .then()
                .onErrorMap(DataIntegrityViolationException.class, e -> new DuplicateException("sku", e));
    }

    @Override
    public Mono<Boolean> updateVariant(UUID id, Map<String, String> attributes, String imageUrl, Long priceVnd,
            Boolean active, Instant now) {
        var sets = new ArrayList<String>();
        sets.add("updated_at = :now");
        if (attributes != null) {
            sets.add("attributes = :attributes");
        }
        if (imageUrl != null) {
            sets.add("image_url = :imageUrl");
        }
        if (priceVnd != null) {
            sets.add("price_vnd = :price");
        }
        if (active != null) {
            sets.add("active = :active");
        }
        GenericExecuteSpec spec = db.sql("UPDATE variants SET " + String.join(", ", sets) + " WHERE id = :id")
                .bind("now", utc(now)).bind("id", id.toString());
        if (attributes != null) {
            spec = spec.bind("attributes", json.writeValueAsString(attributes));
        }
        if (imageUrl != null) {
            spec = spec.bind("imageUrl", imageUrl);
        }
        if (priceVnd != null) {
            spec = spec.bind("price", priceVnd);
        }
        if (active != null) {
            spec = spec.bind("active", active);
        }
        return spec.fetch().rowsUpdated().map(n -> n > 0);
    }

    @Override
    public Mono<Boolean> applyStockLevel(UUID messageId, UUID variantId, int available, long version, Instant now) {
        Mono<Boolean> firstTime = db.sql(
                        "INSERT IGNORE INTO processed_messages (message_id, processed_at) VALUES (:id, :now)")
                .bind("id", messageId.toString()).bind("now", utc(now))
                .fetch().rowsUpdated().map(n -> n == 1);
        // Đọc version có khóa rồi quyết định: chỉ ghi khi version mới lớn hơn (sự kiện đến muộn hoặc gửi lại bị bỏ).
        Mono<Boolean> upsert = db.sql("SELECT version FROM stock_view WHERE variant_id = :variant FOR UPDATE")
                .bind("variant", variantId.toString())
                .map(row -> row.get("version", Long.class)).one()
                .map(java.util.Optional::of).defaultIfEmpty(java.util.Optional.empty())
                .flatMap(current -> {
                    if (current.isPresent() && current.get() >= version) {
                        return Mono.just(false);
                    }
                    String sql = current.isPresent()
                            ? "UPDATE stock_view SET available = :available, version = :version, updated_at = :now WHERE variant_id = :variant"
                            : "INSERT INTO stock_view (variant_id, available, version, updated_at) VALUES (:variant, :available, :version, :now)";
                    return db.sql(sql).bind("variant", variantId.toString()).bind("available", available)
                            .bind("version", version).bind("now", utc(now)).then().thenReturn(true);
                });
        return firstTime.flatMap(first -> first ? upsert : Mono.just(false)).as(tx::transactional);
    }

    // ---------- helpers ----------

    private Map<String, String> attributes(String text) {
        return text == null || text.isBlank() ? Map.of() : json.readValue(text, ATTRIBUTES);
    }

    private static UUID uuid(Readable row, String column) {
        return UUID.fromString(String.valueOf(row.get(column, Object.class)));
    }

    private static UUID uuidOrNull(Readable row, String column) {
        Object value = row.get(column, Object.class);
        return value == null ? null : UUID.fromString(String.valueOf(value));
    }

    private static boolean bool(Readable row, String column) {
        Object value = row.get(column, Object.class);
        return value instanceof Boolean b ? b : value instanceof Number n && n.intValue() != 0;
    }

    private static LocalDateTime utc(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
