-- Thêm 2 màu cho mỗi sản phẩm mẫu (mỗi sản phẩm có 3 màu x 5 size = 15 biến thể), để trang chi tiết có nhiều màu để chọn.
-- Biến thể seq 501..1500: j = seq - 501; sản phẩm p = j / 10 + 1; màu phụ k = 1..2; size = j mod 5.
-- Màu theo vòng 'đỏ','xanh','đen','trắng' bắt đầu từ màu gốc của sản phẩm (V100). SKU thêm mã màu để vẫn duy nhất.
-- inventory-service/.../db/dev-data/V101 dùng cùng công thức id và SKU.
INSERT INTO variants (id, product_id, sku, attributes, price_vnd, active, created_at, updated_at)
SELECT CONCAT('01938000-0000-7000-8003-', LPAD(LOWER(HEX(seq)), 12, '0')),
       CONCAT('01938000-0000-7000-8002-', LPAD(LOWER(HEX(FLOOR((seq - 501) / 10) + 1)), 12, '0')),
       CONCAT('SF-', LPAD(FLOOR((seq - 501) / 10) + 1, 3, '0'), '-', ELT(MOD(seq - 501, 5) + 1, 'S', 'M', 'L', 'XL', 'XXL'),
              '-', ELT(MOD(MOD(FLOOR((seq - 501) / 10), 4) + MOD(FLOOR((seq - 501) / 5), 2) + 1, 4) + 1, 'RED', 'BLU', 'BLK', 'WHT')),
       JSON_OBJECT('size', ELT(MOD(seq - 501, 5) + 1, 'S', 'M', 'L', 'XL', 'XXL'),
                   'color', ELT(MOD(MOD(FLOOR((seq - 501) / 10), 4) + MOD(FLOOR((seq - 501) / 5), 2) + 1, 4) + 1, 'đỏ', 'xanh', 'đen', 'trắng')),
       100000 + MOD(FLOOR((seq - 501) / 10) + 1, 20) * 10000 + MOD(seq - 501, 5) * 5000,
       TRUE, '2026-12-01 00:00:00.000000', '2026-12-01 00:00:00.000000'
FROM seq_501_to_1500;

INSERT INTO stock_view (variant_id, available, version, updated_at)
SELECT CONCAT('01938000-0000-7000-8003-', LPAD(LOWER(HEX(seq)), 12, '0')), 20 + MOD(seq, 31), 0, '2026-12-01 00:00:00.000000'
FROM seq_501_to_1500;
