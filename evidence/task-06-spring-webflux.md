# Task 6: Catalog reactive và tồn kho cập nhật trực tiếp

**Skill:** Spring WebFlux

## Bài toán

Trang sản phẩm được đọc nhiều và cần thấy số còn lại thay đổi mà không tải lại trang.

## Nội dung thực hiện

1. catalog-service dùng WebFlux và R2DBC, không chặn luồng event loop.
2. Consumer reactive nhận sự kiện `StockLevelChanged`, chỉ áp dụng bản có `version` mới hơn.
3. Endpoint SSE `/stock/stream` phát thay đổi. Mỗi client chậm chỉ giữ giá trị mới nhất của từng biến thể (backpressure).

## Link code

- [StockStream.java](../catalog-service/src/main/java/com/shopflow/catalog/application/StockStream.java): Sinks và backpressure
- [CatalogController.java](../catalog-service/src/main/java/com/shopflow/catalog/api/CatalogController.java): API đọc và SSE
- [StockLevelListener.java](../catalog-service/src/main/java/com/shopflow/catalog/infrastructure/messaging/StockLevelListener.java): consumer reactive
- [R2dbcCatalogStore.java](../catalog-service/src/main/java/com/shopflow/catalog/infrastructure/persistence/R2dbcCatalogStore.java): truy vấn R2DBC
- [CatalogIT.java](../catalog-service/src/test/java/com/shopflow/catalog/api/CatalogIT.java): bản chiếu bỏ qua version cũ và message giao lại

## Cách chạy lại

Chạy ở thư mục gốc, bằng JDK 21, MariaDB đang chạy. Dừng 4 service trước nếu đang chạy.

```bash
mvn -pl catalog-service -am verify -Dtest=NONE -Dit.test=CatalogIT -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false
```

## Kết quả

- 3 test đạt, 0 lỗi.
- Mở luồng SSE rồi đặt một đơn: client nhận ngay `{"variantId": "...015", "available": 38}` mà không tải lại.
- Chưa có test tự động riêng cho endpoint SSE, bằng chứng là bản ghi luồng bên dưới.

## Bằng chứng

[Kết quả test](logs/task-06-tests.txt)

[Bản ghi luồng SSE](logs/task-06-sse.txt)

![Trang chi tiết sản phẩm](images/task-06-product-live.png)
