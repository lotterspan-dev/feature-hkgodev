-- order_db: Detail Design 5.4, 5.8, 5.10, 14.6; C13 (outbox_events.correlation_id).
-- Quy ước: UUID do ứng dụng sinh (UUIDv7), tiền BIGINT VND, DATETIME(6) lưu UTC,
-- không ENUM (VARCHAR + CHECK). Khóa chính không đặt tên: MariaDB luôn gọi là PRIMARY.
-- Không xóa cứng đơn hàng, thanh toán; order_status_history và payments chỉ thêm.
-- Bảng BATCH_* nằm ở V2__spring_batch_schema.sql.
-- KHÔNG sửa file này sau khi đã áp dụng: thay đổi schema = V3__...sql.

CREATE TABLE promotions (
    code       VARCHAR(20) NOT NULL,                      -- chữ hoa và số
    type       VARCHAR(10) NOT NULL,
    params     JSON        NOT NULL,                      -- PERCENT: percent; BULK: minQty, percent
    active     BOOLEAN     NOT NULL DEFAULT TRUE,
    valid_from DATETIME(6) NOT NULL,
    valid_to   DATETIME(6) NULL,                          -- NULL là không hết hạn
    PRIMARY KEY (code),
    -- Collation của bảng không phân biệt hoa thường, nên REGEXP phải so ở dạng nhị phân.
    CONSTRAINT ck_promotions_code CHECK (code COLLATE utf8mb4_bin REGEXP '^[A-Z0-9]+$'),
    CONSTRAINT ck_promotions_type CHECK (type IN ('PERCENT', 'BULK')),
    CONSTRAINT ck_promotions_valid_range CHECK (valid_to IS NULL OR valid_to > valid_from)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

CREATE TABLE orders (
    id               UUID         NOT NULL,
    customer_id      UUID         NOT NULL,               -- JWT sub; không FK chéo DB
    status           VARCHAR(12)  NOT NULL,
    subtotal_vnd     BIGINT       NOT NULL,
    discount_vnd     BIGINT       NOT NULL DEFAULT 0,
    total_vnd        BIGINT       NOT NULL,
    promo_code       VARCHAR(20)  NULL,
    idempotency_key  UUID         NOT NULL,
    request_hash     CHAR(64)     NOT NULL,               -- SHA-256: cùng key khác nội dung → 422 (BR-13)
    shipping_name    VARCHAR(100) NOT NULL,               -- bản chụp (BR-14)
    shipping_phone   VARCHAR(20)  NOT NULL,
    shipping_address VARCHAR(300) NOT NULL,
    locale           VARCHAR(5)   NOT NULL DEFAULT 'vi',  -- ngôn ngữ lúc tạo đơn (BR-21)
    expires_at       DATETIME(6)  NULL,                   -- đặt khi sang RESERVED
    cancel_reason    VARCHAR(30)  NULL,                   -- mã ở 6.7
    version          BIGINT       NOT NULL DEFAULT 0,     -- @Version
    created_at       DATETIME(6)  NOT NULL,
    updated_at       DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_orders_customer_idempotency UNIQUE (customer_id, idempotency_key),
    CONSTRAINT fk_orders_promotion FOREIGN KEY (promo_code) REFERENCES promotions (code),
    CONSTRAINT ck_orders_status CHECK (status IN ('PENDING', 'RESERVED', 'PAID', 'SHIPPED', 'CANCELLED')),
    CONSTRAINT ck_orders_total CHECK (total_vnd = subtotal_vnd - discount_vnd),
    -- Money không âm (10.4); kèm ck_orders_total suy ra discount <= subtotal.
    CONSTRAINT ck_orders_amounts CHECK (subtotal_vnd >= 0 AND discount_vnd >= 0 AND total_vnd >= 0),
    CONSTRAINT ck_orders_locale CHECK (locale IN ('vi', 'en')),
    INDEX ix_orders_customer_created (customer_id, created_at DESC),   -- lịch sử đơn của khách
    INDEX ix_orders_status_created (status, created_at)                -- admin lọc theo trạng thái
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

-- Tên và giá chụp lúc tạo đơn, có chủ đích (BR-21): không đổi khi catalog đổi.
CREATE TABLE order_items (
    order_id       UUID         NOT NULL,
    variant_id     UUID         NOT NULL,                 -- không FK chéo DB
    sku            VARCHAR(40)  NOT NULL,
    product_name   VARCHAR(200) NOT NULL,
    quantity       INT          NOT NULL,
    unit_price_vnd BIGINT       NOT NULL,
    PRIMARY KEY (order_id, variant_id),
    CONSTRAINT fk_order_items_order FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT ck_order_items_quantity CHECK (quantity > 0),
    CONSTRAINT ck_order_items_unit_price CHECK (unit_price_vnd >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

-- Chỉ thêm. MariaDB không có index một phần (14.6): cột sinh approved_order_id = order_id khi
-- APPROVED, ngược lại NULL; UNIQUE trên cột đó cho phép nhiều NULL nhưng chỉ một APPROVED mỗi đơn.
CREATE TABLE payments (
    id                UUID        NOT NULL,
    order_id          UUID        NOT NULL,
    status            VARCHAR(10) NOT NULL,
    transaction_id    VARCHAR(64) NOT NULL,
    amount_vnd        BIGINT      NOT NULL,
    approved_order_id UUID AS (IF(status = 'APPROVED', order_id, NULL)) PERSISTENT,
    created_at        DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_payments_order FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT uk_payments_approved_order UNIQUE (approved_order_id),
    CONSTRAINT uk_payments_transaction UNIQUE (transaction_id),
    CONSTRAINT ck_payments_status CHECK (status IN ('APPROVED', 'DECLINED', 'REFUNDED')),
    CONSTRAINT ck_payments_amount CHECK (amount_vnd >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

-- Chỉ thêm. Thời điểm sang PAID dùng cho báo cáo (BR-11).
CREATE TABLE order_status_history (
    id          UUID         NOT NULL,
    order_id    UUID         NOT NULL,
    from_status VARCHAR(12)  NULL,                        -- NULL khi tạo đơn
    to_status   VARCHAR(12)  NOT NULL,
    reason      VARCHAR(200) NULL,
    created_at  DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_order_status_history_order FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT ck_order_status_history_from CHECK
        (from_status IS NULL OR from_status IN ('PENDING', 'RESERVED', 'PAID', 'SHIPPED', 'CANCELLED')),
    CONSTRAINT ck_order_status_history_to CHECK
        (to_status IN ('PENDING', 'RESERVED', 'PAID', 'SHIPPED', 'CANCELLED')),
    INDEX ix_order_status_history_order_created (order_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

-- Ghi bởi dailySalesJob, ghi lại được nhiều lần (INSERT ... ON DUPLICATE KEY UPDATE).
CREATE TABLE daily_sales (
    sales_date  DATE        NOT NULL,                     -- ngày theo Asia/Ho_Chi_Minh
    sku         VARCHAR(40) NOT NULL,
    units       INT         NOT NULL,
    revenue_vnd BIGINT      NOT NULL,
    updated_at  DATETIME(6) NOT NULL,
    PRIMARY KEY (sales_date, sku)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

-- Transactional outbox (8.2, ADR 0003), giống inventory_db.
CREATE TABLE outbox_events (
    id             UUID        NOT NULL,                  -- messageId của Envelope
    aggregate_id   UUID        NOT NULL,                  -- khóa Kafka: orderId (C8)
    type           VARCHAR(60) NOT NULL,
    payload        JSON        NOT NULL,
    correlation_id VARCHAR(64) NOT NULL,                  -- C13
    created_at     DATETIME(6) NOT NULL,
    published_at   DATETIME(6) NULL,
    PRIMARY KEY (id),
    INDEX ix_outbox_events_published_created (published_at, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

CREATE TABLE processed_messages (
    message_id   UUID        NOT NULL,
    processed_at DATETIME(6) NOT NULL,
    PRIMARY KEY (message_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

-- 5.10: cùng cấu trúc ở cả 4 database, không khóa ngoại, chỉ thêm.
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
