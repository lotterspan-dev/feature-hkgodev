-- T03.2: ref chứa lý do điều chỉnh tồn, mà reason được phép tới 200 ký tự (Detail Design 6.6),
-- trong khi 5.8 đặt ref VARCHAR(100). Nới cột thay vì cắt lý do. Chờ cập nhật 5.8 cho khớp.
ALTER TABLE stock_movements MODIFY ref VARCHAR(200) NULL;
