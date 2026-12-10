-- Dữ liệu mẫu cho profile dev (Detail Design 18.4): 3 mã khuyến mãi (PERCENT, BULK, hết hạn).

INSERT INTO promotions (code, type, params, active, valid_from, valid_to) VALUES
    ('SALE10',    'PERCENT', '{"percent": 10}',              TRUE, '2026-01-01 00:00:00.000000', NULL),
    ('BULK3',     'BULK',    '{"minQty": 3, "percent": 5}',  TRUE, '2026-01-01 00:00:00.000000', NULL),
    ('EXPIRED20', 'PERCENT', '{"percent": 20}',              TRUE, '2025-01-01 00:00:00.000000', '2025-12-31 16:59:59.999999');
