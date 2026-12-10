-- Ảnh mẫu theo danh mục cho 100 sản phẩm dev: danh mục 1 (Áo) → shirts, 2 (Quần) → pants, 3 (Giày) → shoes.
-- File SVG nằm ở web-ui/public/products/<nhóm>-<1..8>.svg (8 màu mỗi nhóm), phục vụ cùng origin với web-ui.
-- Quản trị viên thay bằng ảnh thật qua PATCH /admin/products/{id} (imageUrl).
UPDATE products
SET image_url = CONCAT('/products/', ELT(MOD(CONV(RIGHT(id, 12), 16, 10) - 1, 3) + 1, 'shirts', 'pants', 'shoes'),
                       '-', MOD(FLOOR((CONV(RIGHT(id, 12), 16, 10) - 1) / 3), 8) + 1, '.svg');
