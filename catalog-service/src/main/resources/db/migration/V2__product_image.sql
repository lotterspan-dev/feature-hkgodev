-- Ảnh đại diện sản phẩm: đường dẫn hoặc URL http(s), tối đa 500 ký tự; NULL = chưa có ảnh.
ALTER TABLE products ADD COLUMN image_url VARCHAR(500) NULL AFTER category_id;
