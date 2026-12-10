-- Dữ liệu mẫu cho profile dev (Detail Design 18.4): 3 danh mục, 100 sản phẩm, 500 biến thể.
-- Chỉ nạp khi spring.flyway.locations có classpath:db/dev-data (application-dev.yml).
-- Id theo công thức cố định, dùng chung với inventory_db (không FK chéo DB):
--   danh mục k  = 01938000-0000-7000-8001-<k hex 12>
--   sản phẩm p  = 01938000-0000-7000-8002-<p hex 12>
--   biến thể v  = 01938000-0000-7000-8003-<v hex 12>, thuộc sản phẩm CEIL(v/5)
-- SKU = SF-<p 3 chữ số>-<size>. Bảng seq_1_to_N do Sequence engine của MariaDB cung cấp.

INSERT INTO categories (id, parent_id, active)
SELECT CONCAT('01938000-0000-7000-8001-', LPAD(LOWER(HEX(seq)), 12, '0')), NULL, TRUE
FROM seq_1_to_3;

INSERT INTO category_translations (category_id, locale, name)
SELECT CONCAT('01938000-0000-7000-8001-', LPAD(LOWER(HEX(seq)), 12, '0')), l.locale,
       ELT(seq, IF(l.locale = 'vi', 'Áo', 'Shirts'), IF(l.locale = 'vi', 'Quần', 'Pants'), IF(l.locale = 'vi', 'Giày', 'Shoes'))
FROM seq_1_to_3
CROSS JOIN (SELECT 'vi' AS locale UNION ALL SELECT 'en') l;

INSERT INTO products (id, category_id, active, created_at, updated_at)
SELECT CONCAT('01938000-0000-7000-8002-', LPAD(LOWER(HEX(seq)), 12, '0')),
       CONCAT('01938000-0000-7000-8001-', LPAD(LOWER(HEX(MOD(seq - 1, 3) + 1)), 12, '0')),
       TRUE, '2026-12-01 00:00:00.000000', '2026-12-01 00:00:00.000000'
FROM seq_1_to_100;

-- Bản vi bắt buộc; bản en có cho sản phẩm chẵn để thử lùi về vi (BR-19) với sản phẩm lẻ.
INSERT INTO product_translations (product_id, locale, name, description)
SELECT CONCAT('01938000-0000-7000-8002-', LPAD(LOWER(HEX(seq)), 12, '0')), 'vi',
       CONCAT(ELT(MOD(seq - 1, 3) + 1, 'Áo', 'Quần', 'Giày'), ' mẫu ', LPAD(seq, 3, '0')),
       CONCAT('Sản phẩm mẫu số ', seq, ' cho môi trường dev.')
FROM seq_1_to_100;

INSERT INTO product_translations (product_id, locale, name, description)
SELECT CONCAT('01938000-0000-7000-8002-', LPAD(LOWER(HEX(seq)), 12, '0')), 'en',
       CONCAT(ELT(MOD(seq - 1, 3) + 1, 'Shirt', 'Pants', 'Shoes'), ' sample ', LPAD(seq, 3, '0')),
       CONCAT('Sample product ', seq, ' for the dev environment.')
FROM seq_1_to_100
WHERE MOD(seq, 2) = 0;

-- 5 biến thể mỗi sản phẩm (size S..XXL), giá 100.000 đến 335.000 VND.
INSERT INTO variants (id, product_id, sku, attributes, price_vnd, active, created_at, updated_at)
SELECT CONCAT('01938000-0000-7000-8003-', LPAD(LOWER(HEX(seq)), 12, '0')),
       CONCAT('01938000-0000-7000-8002-', LPAD(LOWER(HEX(CEIL(seq / 5))), 12, '0')),
       CONCAT('SF-', LPAD(CEIL(seq / 5), 3, '0'), '-', ELT(MOD(seq - 1, 5) + 1, 'S', 'M', 'L', 'XL', 'XXL')),
       JSON_OBJECT('size', ELT(MOD(seq - 1, 5) + 1, 'S', 'M', 'L', 'XL', 'XXL'),
                   'color', ELT(MOD(CEIL(seq / 5) - 1, 4) + 1, 'đỏ', 'xanh', 'đen', 'trắng')),
       100000 + MOD(CEIL(seq / 5), 20) * 10000 + MOD(seq - 1, 5) * 5000,
       TRUE, '2026-12-01 00:00:00.000000', '2026-12-01 00:00:00.000000'
FROM seq_1_to_500;
