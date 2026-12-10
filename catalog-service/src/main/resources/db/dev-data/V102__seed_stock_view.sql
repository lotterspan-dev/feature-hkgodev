-- Bản chiếu tồn kho cho 500 biến thể mẫu, cùng công thức với inventory-service/.../db/dev-data (on_hand = 20 + MOD(seq, 31),
-- reserved = 0, version = 0). Seed SQL của inventory không phát StockLevelChanged nên stock_view phải nạp sẵn,
-- nếu không mọi sản phẩm mẫu hiện "Hết hàng". Sự kiện thật sau đó (version lớn hơn) ghi đè bình thường.
INSERT INTO stock_view (variant_id, available, version, updated_at)
SELECT CONCAT('01938000-0000-7000-8003-', LPAD(LOWER(HEX(seq)), 12, '0')), 20 + MOD(seq, 31), 0, '2026-12-01 00:00:00.000000'
FROM seq_1_to_500;
