# Task 2: Khuyến mãi và thanh toán mở rộng được

**Skill:** Software Design Patterns

## Bài toán

Hệ thống có nhiều loại khuyến mãi và sau này sẽ đổi cổng thanh toán. Nếu viết bằng chuỗi `if/else` trong service đặt hàng thì mỗi lần thêm loại mới phải sửa code đã chạy ổn.

## Nội dung thực hiện

1. **Strategy:** `DiscountPolicy`, với `PercentageDiscount` và `BulkDiscount`.
2. **Factory:** `DiscountPolicyFactory` chọn policy theo mã khuyến mãi.
3. **Port và Adapter:** domain chỉ biết `PaymentGateway`, hạ tầng cài đặt `FakePaymentGateway`.
4. **Decorator:** `LoggingPaymentGateway` thêm log mà không sửa cổng, và không ghi dữ liệu thanh toán.
5. **Observer:** `OrderStatusListener` nhận sự kiện đổi trạng thái, ghi lịch sử và message của bước saga tiếp theo.

## Link code

- [DiscountPolicy.java](../order-service/src/main/java/com/shopflow/order/domain/pricing/DiscountPolicy.java): interface chiến lược
- [DiscountPolicyFactory.java](../order-service/src/main/java/com/shopflow/order/domain/pricing/DiscountPolicyFactory.java): chọn chiến lược theo mã
- [PaymentGateway.java](../order-service/src/main/java/com/shopflow/order/domain/port/PaymentGateway.java): port
- [FakePaymentGateway.java](../order-service/src/main/java/com/shopflow/order/infrastructure/payment/FakePaymentGateway.java): adapter
- [LoggingPaymentGateway.java](../order-service/src/main/java/com/shopflow/order/infrastructure/payment/LoggingPaymentGateway.java): decorator
- [OrderStatusListener.java](../order-service/src/main/java/com/shopflow/order/application/OrderStatusListener.java): observer
- [DiscountTest.java](../order-service/src/test/java/com/shopflow/order/domain/pricing/DiscountTest.java): test, gồm thêm loại mới mà không sửa PricingService

## Cách chạy lại

Chạy ở thư mục gốc, bằng JDK 21, MariaDB đang chạy. Dừng 4 service trước nếu đang chạy.

```bash
mvn -pl order-service -am test -Dtest='DiscountTest,OrderDomainTest' -Dsurefire.failIfNoSpecifiedTests=false
```

## Kết quả

- 35 test đạt, 0 lỗi.
- Test `newPolicyTypeWithoutTouchingPricingService` thêm một loại khuyến mãi mới mà không sửa code tính giá (Open/Closed).
- Đơn thật dùng mã `SALE10`: tạm tính 300.000, giảm 30.000, còn 270.000 VND.

## Bằng chứng

[Kết quả test](logs/task-02-tests.txt)

[Đơn dùng mã SALE10](logs/task-01-order-flow.txt)
