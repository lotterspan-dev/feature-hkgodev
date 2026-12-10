-- inventory_db: Detail Design 5.3, 5.8, 5.10, 14.6; C13 (outbox_events.correlation_id).
-- Inventory là nguồn sự thật về tồn kho. Bất biến on_hand >= 0, 0 <= reserved <= on_hand được giữ
-- ở cả DB (CHECK) để không lệnh nào, kể cả SQL tay, bán quá tồn.
-- Quy ước: UUID do ứng dụng sinh (UUIDv7), DATETIME(6) lưu UTC, không ENUM (VARCHAR + CHECK).
-- Khóa chính không đặt tên: MariaDB luôn gọi là PRIMARY.
-- Bảng BATCH_* nằm ở V2__spring_batch_schema.sql.
-- KHÔNG sửa file này sau khi đã áp dụng: thay đổi schema = V3__...sql.

CREATE TABLE inventory_items (
    variant_id UUID        NOT NULL,                      -- cùng id với variants ở catalog_db, không FK chéo DB
    sku        VARCHAR(40) NOT NULL,                      -- bản sao để đọc nhanh, không dùng tra cứu chính
    on_hand    INT         NOT NULL,
    reserved   INT         NOT NULL DEFAULT 0,
    version    BIGINT      NOT NULL DEFAULT 0,            -- @Version; kèm trong StockLevelChanged
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (variant_id),
    CONSTRAINT ck_inventory_items_on_hand CHECK (on_hand >= 0),
    CONSTRAINT ck_inventory_items_reserved CHECK (reserved >= 0),
    CONSTRAINT ck_inventory_items_reserved_le_on_hand CHECK (reserved <= on_hand)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

CREATE TABLE reservations (
    id             UUID        NOT NULL,
    order_id       UUID        NOT NULL,
    status         VARCHAR(12) NOT NULL,
    release_reason VARCHAR(30) NULL,
    expires_at     DATETIME(6) NOT NULL,                  -- created_at + 15 phút
    created_at     DATETIME(6) NOT NULL,
    updated_at     DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_reservations_order UNIQUE (order_id),   -- ReserveStock gửi lại không giữ thêm (8.3)
    CONSTRAINT ck_reservations_status CHECK (status IN ('ACTIVE', 'COMMITTED', 'RELEASED')),
    -- 5.8: release_reason "có khi RELEASED" (7.2: ACTIVE hay COMMITTED đều sang RELEASED kèm lý do).
    CONSTRAINT ck_reservations_release_reason CHECK ((status = 'RELEASED') = (release_reason IS NOT NULL)),
    INDEX ix_reservations_status_expires (status, expires_at)   -- expireReservationsJob
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

CREATE TABLE reservation_lines (
    reservation_id UUID NOT NULL,
    variant_id     UUID NOT NULL,
    quantity       INT  NOT NULL,
    PRIMARY KEY (reservation_id, variant_id),
    CONSTRAINT fk_reservation_lines_reservation FOREIGN KEY (reservation_id) REFERENCES reservations (id),
    CONSTRAINT fk_reservation_lines_item FOREIGN KEY (variant_id) REFERENCES inventory_items (variant_id),
    CONSTRAINT ck_reservation_lines_quantity CHECK (quantity > 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

-- Chỉ thêm, không sửa, không xóa.
CREATE TABLE stock_movements (
    id         UUID         NOT NULL,
    variant_id UUID         NOT NULL,
    type       VARCHAR(10)  NOT NULL,
    quantity   INT          NOT NULL,                     -- số thay đổi; ADJUST có thể âm
    ref        VARCHAR(100) NULL,                         -- order id, reservation id hoặc lý do điều chỉnh
    created_at DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_stock_movements_item FOREIGN KEY (variant_id) REFERENCES inventory_items (variant_id),
    CONSTRAINT ck_stock_movements_type CHECK (type IN ('RECEIPT', 'RESERVE', 'RELEASE', 'COMMIT', 'ADJUST')),
    INDEX ix_stock_movements_variant_created (variant_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

-- Transactional outbox (8.2, ADR 0003). Ghi cùng transaction với thay đổi nghiệp vụ.
-- aggregate_id = khóa Kafka do từng loại message khai báo (orderId; variantId cho StockLevelChanged, C8).
-- MariaDB không có index một phần: index (published_at, created_at) đưa dòng chưa gửi (NULL) lên đầu.
CREATE TABLE outbox_events (
    id             UUID        NOT NULL,                  -- dùng làm messageId của Envelope
    aggregate_id   UUID        NOT NULL,
    type           VARCHAR(60) NOT NULL,                  -- tên message (14.5)
    payload        JSON        NOT NULL,
    correlation_id VARCHAR(64) NOT NULL,                  -- C13
    created_at     DATETIME(6) NOT NULL,
    published_at   DATETIME(6) NULL,                      -- NULL là chưa gửi
    PRIMARY KEY (id),
    INDEX ix_outbox_events_published_created (published_at, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

-- Chống xử lý trùng message Kafka (8.3): INSERT trong cùng transaction xử lý.
CREATE TABLE processed_messages (
    message_id   UUID        NOT NULL,
    processed_at DATETIME(6) NOT NULL,
    PRIMARY KEY (message_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

-- 5.10: cùng cấu trúc ở cả 4 database, không khóa ngoại, chỉ thêm.
CREATE TABLE audit_events (
    id             UUID        NOT NULL,
    occurred_at    DATETIME(6) NOT NULL,
    actor_id       UUID        NULL,                      -- NULL khi job hệ thống (expireReservationsJob)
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
