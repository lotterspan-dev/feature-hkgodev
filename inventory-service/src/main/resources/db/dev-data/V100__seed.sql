-- Dữ liệu mẫu cho profile dev (Detail Design 18.4): tồn kho cho 500 biến thể mẫu của catalog_db.
-- variant_id và sku theo cùng công thức với catalog-service/.../db/dev-data/V100__seed.sql.
-- Mỗi lần nhập kho có một dòng stock_movements RECEIPT (bất biến: mọi thay đổi tồn đều ghi movement).

INSERT INTO inventory_items (variant_id, sku, on_hand, reserved, version, created_at, updated_at)
SELECT CONCAT('01938000-0000-7000-8003-', LPAD(LOWER(HEX(seq)), 12, '0')),
       CONCAT('SF-', LPAD(CEIL(seq / 5), 3, '0'), '-', ELT(MOD(seq - 1, 5) + 1, 'S', 'M', 'L', 'XL', 'XXL')),
       20 + MOD(seq, 31), 0, 0, '2026-12-01 00:00:00.000000', '2026-12-01 00:00:00.000000'
FROM seq_1_to_500;

INSERT INTO stock_movements (id, variant_id, type, quantity, ref, created_at)
SELECT CONCAT('01938000-0000-7000-8004-', LPAD(LOWER(HEX(seq)), 12, '0')),
       CONCAT('01938000-0000-7000-8003-', LPAD(LOWER(HEX(seq)), 12, '0')),
       'RECEIPT', 20 + MOD(seq, 31), 'dev-seed', '2026-12-01 00:00:00.000000'
FROM seq_1_to_500;
