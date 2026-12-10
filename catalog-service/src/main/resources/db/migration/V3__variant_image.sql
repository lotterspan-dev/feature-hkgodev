-- Ảnh theo màu của biến thể: đường dẫn hoặc URL http(s), tối đa 500 ký tự; NULL = dùng ảnh đại diện của sản phẩm.
ALTER TABLE variants ADD COLUMN image_url VARCHAR(500) NULL AFTER attributes;
