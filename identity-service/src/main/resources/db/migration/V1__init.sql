-- identity_db: Detail Design 5.1, 5.8, 5.10, 14.6.
-- Quy ước: UUID do ứng dụng sinh (UUIDv7), DATETIME(6) lưu UTC, không ENUM (VARCHAR + CHECK).
-- Khóa chính không đặt tên: MariaDB luôn gọi là PRIMARY (đặt tên chỉ sinh cảnh báo 1280).
-- Charset/collation ghi rõ ở từng bảng để schema không phụ thuộc cấu hình server:
-- utf8mb4_uca1400_ai_ci không phân biệt hoa thường, nên UNIQUE email cũng vậy (BR-10).
-- KHÔNG sửa file này sau khi đã áp dụng: thay đổi schema = V2__...sql.

CREATE TABLE users (
    id            UUID         NOT NULL,
    email         VARCHAR(254) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,                  -- BCrypt
    full_name     VARCHAR(100) NOT NULL,
    enabled       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    DATETIME(6)  NOT NULL,
    updated_at    DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_users_email UNIQUE (email)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

CREATE TABLE user_roles (
    user_id UUID        NOT NULL,
    role    VARCHAR(20) NOT NULL,
    PRIMARY KEY (user_id, role),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_user_roles_role CHECK (role IN ('CUSTOMER', 'ADMIN'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;

-- 5.10: cùng cấu trúc ở cả 4 database, không khóa ngoại, chỉ thêm (không UPDATE/DELETE
-- ngoài purgeAuditJob xóa dòng quá 365 ngày). details không chứa mật khẩu, token, dữ liệu thanh toán.
-- Kiểu JSON của MariaDB là LONGTEXT kèm CHECK JSON_VALID tự sinh.
CREATE TABLE audit_events (
    id             UUID        NOT NULL,
    occurred_at    DATETIME(6) NOT NULL,
    actor_id       UUID        NULL,                      -- sub của JWT; NULL khi job hệ thống
    action         VARCHAR(60) NOT NULL,                  -- ví dụ ROLE_CHANGED, ADMIN_BOOTSTRAPPED
    resource_type  VARCHAR(40) NOT NULL,                  -- ví dụ USER
    resource_id    VARCHAR(64) NOT NULL,
    details        JSON        NULL,
    correlation_id VARCHAR(64) NOT NULL,
    PRIMARY KEY (id),
    INDEX ix_audit_events_occurred_at (occurred_at),
    INDEX ix_audit_events_actor_occurred (actor_id, occurred_at),
    INDEX ix_audit_events_action_occurred (action, occurred_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_uca1400_ai_ci;
