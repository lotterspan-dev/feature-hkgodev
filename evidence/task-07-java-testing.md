# Task 7: Kiểm thử saga và kiến trúc

**Skill:** Java Testing

## Bài toán

Lỗi của saga chỉ lộ ra khi message trùng, thiếu hàng, thanh toán bị từ chối hoặc hết hạn. Quy tắc phân tầng cũng dễ bị phá dần mà không ai thấy.

## Nội dung thực hiện

1. `SagaIT` kiểm các bước bù: thiếu hàng, thanh toán bị từ chối, cam kết thất bại phải hoàn tiền, hết hạn, hủy đơn đã trả.
2. Test tích hợp dùng MariaDB thật (mỗi context một schema) và Kafka nhúng `@EmbeddedKafka`.
3. Đồng hồ tiêm vào (`Clock`) để thử hết hạn mà không `Thread.sleep`.
4. ArchUnit ở cả 4 service: domain không phụ thuộc framework, không có vòng phụ thuộc.

## Link code

- [SagaIT.java](../order-service/src/test/java/com/shopflow/order/application/SagaIT.java): các kịch bản saga
- [ArchitectureTest.java](../order-service/src/test/java/com/shopflow/order/ArchitectureTest.java): quy tắc phân tầng
- [OrderDomainTest.java](../order-service/src/test/java/com/shopflow/order/domain/OrderDomainTest.java): chuyển trạng thái đơn
- [ReservationServiceIT.java](../inventory-service/src/test/java/com/shopflow/inventory/application/ReservationServiceIT.java): test chạy đua

## Cách chạy lại

Chạy ở thư mục gốc, bằng JDK 21, MariaDB đang chạy. Dừng 4 service trước nếu đang chạy.

```bash
mvn clean verify
```

## Kết quả

- `mvn clean verify`: 180 test đạt, 0 lỗi, `BUILD SUCCESS`.
- Riêng `SagaIT` và ArchUnit: 18 test đạt.

## Bằng chứng

[Kết quả saga và ArchUnit](logs/task-07-tests.txt)

[Tóm tắt mvn clean verify](logs/task-07-mvn-verify.txt)
