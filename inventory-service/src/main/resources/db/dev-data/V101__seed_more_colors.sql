-- Tồn kho cho 1000 biến thể màu phụ của catalog (catalog-service/.../db/dev-data/V103), cùng công thức id và SKU.
INSERT INTO inventory_items (variant_id, sku, on_hand, reserved, version, created_at, updated_at)
SELECT CONCAT('01938000-0000-7000-8003-', LPAD(LOWER(HEX(seq)), 12, '0')),
       CONCAT('SF-', LPAD(FLOOR((seq - 501) / 10) + 1, 3, '0'), '-', ELT(MOD(seq - 501, 5) + 1, 'S', 'M', 'L', 'XL', 'XXL'),
              '-', ELT(MOD(MOD(FLOOR((seq - 501) / 10), 4) + MOD(FLOOR((seq - 501) / 5), 2) + 1, 4) + 1, 'RED', 'BLU', 'BLK', 'WHT')),
       20 + MOD(seq, 31), 0, 0, '2026-12-01 00:00:00.000000', '2026-12-01 00:00:00.000000'
FROM seq_501_to_1500;

INSERT INTO stock_movements (id, variant_id, type, quantity, ref, created_at)
SELECT CONCAT('01938000-0000-7000-8004-', LPAD(LOWER(HEX(seq)), 12, '0')),
       CONCAT('01938000-0000-7000-8003-', LPAD(LOWER(HEX(seq)), 12, '0')),
       'RECEIPT', 20 + MOD(seq, 31), 'dev-seed', '2026-12-01 00:00:00.000000'
FROM seq_501_to_1500;
