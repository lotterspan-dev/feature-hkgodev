-- catalog_db: Detail Design 5.2, 5.8, 5.10, 14.6.
-- Quy ước: UUID do ứng dụng sinh (UUIDv7), DATETIME(6) lưu UTC, không ENUM (VARCHAR + CHECK).
-- Khóa chính không đặt tên: MariaDB luôn gọi là PRIMARY.
-- Charset/collation ghi rõ ở từng bảng; utf8mb4_uca1400_ai_ci không phân biệt hoa thường,
-- nên UNIQUE (locale, name) và UNIQUE sku cũng vậy.
-- Không xóa cứng: ẩn bằng active (BR-15, BR-16, BR-18). Catalog không có outbox (C4).
-- KHÔNG sửa file này sau khi đã áp dụng: thay đổi schema = V2__...sql.

CREATE TABLE categories (
    id        UUID    NOT NULL,
    parent_id UUID    NULL,                               -- NULL là danh mục gốc
    active    BOOLEAN NOT NULL DEFAULT TRUE,              -- ẩn khỏi bộ lọc, không ẩn sản phẩm (BR-18)
    PRIMARY KEY (id),
    CONSTRAINT fk_categories_parent FOREIGN KEY (parent_id) REFERENCES categories (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

CREATE TABLE category_translations (
    category_id UUID         NOT NULL,
    locale      VARCHAR(5)   NOT NULL,
    name        VARCHAR(100) NOT NULL,
    PRIMARY KEY (category_id, locale),
    CONSTRAINT fk_category_translations_category FOREIGN KEY (category_id) REFERENCES categories (id),
    CONSTRAINT uk_category_translations_locale_name UNIQUE (locale, name),
    CONSTRAINT ck_category_translations_locale CHECK (locale IN ('vi', 'en'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

CREATE TABLE products (
    id          UUID        NOT NULL,
    category_id UUID        NOT NULL,
    active      BOOLEAN     NOT NULL DEFAULT FALSE,       -- sản phẩm mới ở trạng thái ẩn (BR-15)
    created_at  DATETIME(6) NOT NULL,
    updated_at  DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_products_category FOREIGN KEY (category_id) REFERENCES categories (id),
    INDEX ix_products_category_active (category_id, active)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

CREATE TABLE product_translations (
    product_id  UUID         NOT NULL,
    locale      VARCHAR(5)   NOT NULL,
    name        VARCHAR(200) NOT NULL,
    description TEXT         NULL,
    PRIMARY KEY (product_id, locale),
    CONSTRAINT fk_product_translations_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT ck_product_translations_locale CHECK (locale IN ('vi', 'en')),
    INDEX ix_product_translations_locale_name (locale, name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

CREATE TABLE variants (
    id         UUID        NOT NULL,
    product_id UUID        NOT NULL,
    sku        VARCHAR(40) NOT NULL,                      -- không đổi sau khi tạo; validate bắt chữ hoa
    attributes JSON        NOT NULL DEFAULT '{}',         -- size, color
    price_vnd  BIGINT      NOT NULL,
    active     BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_variants_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT uk_variants_sku UNIQUE (sku),
    CONSTRAINT ck_variants_price_vnd CHECK (price_vnd >= 0),
    INDEX ix_variants_product (product_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

-- Bản chiếu tồn kho từ sự kiện StockLevelChanged; không FK tới variants (5.6).
-- Chỉ ghi khi version của sự kiện lớn hơn bản đang lưu (8.3).
CREATE TABLE stock_view (
    variant_id UUID        NOT NULL,
    available  INT         NOT NULL,                      -- on_hand - reserved
    version    BIGINT      NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (variant_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

-- Chống xử lý trùng message Kafka (8.3).
CREATE TABLE processed_messages (
    message_id   UUID        NOT NULL,
    processed_at DATETIME(6) NOT NULL,
    PRIMARY KEY (message_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

-- 5.10: cùng cấu trúc ở cả 4 database, không khóa ngoại, chỉ thêm. Ghi bằng R2DBC.
CREATE TABLE audit_events (
    id             UUID        NOT NULL,
    occurred_at    DATETIME(6) NOT NULL,
    actor_id       UUID        NULL,
    action         VARCHAR(60) NOT NULL,
    resource_type  VARCHAR(40) NOT NULL,
    resource_id    VARCHAR(64) NOT NULL,
    details        JSON        NULL,
    correlation_id VARCHAR(64) NOT NULL,
    PRIMARY KEY (id),
    INDEX ix_audit_events_occurred_at (occurred_at),
    INDEX ix_audit_events_actor_occurred (actor_id, occurred_at),
    INDEX ix_audit_events_action_occurred (action, occurred_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;
