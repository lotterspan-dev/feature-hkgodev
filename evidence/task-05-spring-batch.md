# Task 5: Hết hạn giữ hàng và gộp doanh thu ngày

**Skill:** Spring Batch

## Bài toán

Đơn giữ hàng mà không thanh toán phải được nhả. Báo cáo doanh thu cần gộp theo ngày và theo SKU, chạy lại không được cộng đôi.

## Nội dung thực hiện

1. `expireReservationsJob`: đọc phân trang theo khóa, chunk 100, mỗi đơn nhả trong một transaction riêng. Chạy lại hoặc chạy đua với thanh toán thì đúng một bên thắng.
2. `dailySalesJob`: bước tasklet xóa số cũ của ngày, bước chunk 500 upsert theo `(sales_date, sku)`, có retry lỗi tạm thời và skip dòng lỗi.
3. Ranh giới ngày tính theo giờ Việt Nam trong khi dữ liệu lưu UTC.

## Link code

- [ExpireReservationsJob.java](../inventory-service/src/main/java/com/shopflow/inventory/infrastructure/batch/ExpireReservationsJob.java): job nhả hàng hết hạn
- [DailySalesJob.java](../order-service/src/main/java/com/shopflow/order/infrastructure/batch/DailySalesJob.java): job gộp doanh thu
- [ExpireReservationsJobIT.java](../inventory-service/src/test/java/com/shopflow/inventory/infrastructure/batch/ExpireReservationsJobIT.java): chỉ nhả đơn quá hạn, chạy lại không đổi gì

## Cách chạy lại

Chạy ở thư mục gốc, bằng JDK 21, MariaDB đang chạy. Dừng 4 service trước nếu đang chạy.

```bash
mvn -pl inventory-service -am verify -Dtest=NONE -Dit.test=ExpireReservationsJobIT -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false
```

## Kết quả

- 1 test đạt: chỉ nhả reservation quá hạn, chạy lại không đổi gì.
- Chạy `dailySalesJob` hai lần cho ngày 2026-12-10 đều `COMPLETED`, báo cáo ra tổng 3 sản phẩm, 420.000 VND, không nhân đôi.
- Báo cáo tính doanh thu theo giá dòng hàng, chưa trừ khuyến mãi.

## Bằng chứng

[Kết quả test](logs/task-05-tests.txt)

[Chạy job qua API](logs/task-05-daily-sales.txt)

![Màn báo cáo doanh thu](images/task-05-report.png)
