# Task 1: Chống bán quá tồn và xử lý message trùng

**Skill:** Database Consistency

## Bài toán

Nhiều đơn cùng mua một lượng hàng có hạn. Nếu đọc tồn kho rồi mới trừ, hai giao dịch có thể cùng thấy "còn đủ" và bán vượt số hàng đang có. Ngoài ra Kafka giao message ít nhất một lần, nên một lệnh giữ hàng có thể đến hai lần.

## Nội dung thực hiện

1. Giữ hàng bằng một câu `UPDATE ... SET reserved = reserved + ? WHERE on_hand - reserved >= ?`. InnoDB khóa dòng và đánh giá lại điều kiện sau khi chờ khóa, nên không cần đọc trước.
2. Một đơn nhiều dòng được giữ trong một transaction: thiếu một dòng thì rollback tất cả.
3. Khóa các dòng theo `variant_id` tăng dần để tránh deadlock.
4. Outbox: dữ liệu và message được ghi trong cùng transaction, publisher gửi sau bằng `FOR UPDATE SKIP LOCKED`.
5. Consumer ghi `processed_messages` trong cùng transaction xử lý, nên message giao lại không trừ kho lần hai.

## Link code

- [ConditionalUpdateStrategy.java](../inventory-service/src/main/java/com/shopflow/inventory/infrastructure/persistence/lock/ConditionalUpdateStrategy.java): câu UPDATE có điều kiện
- [ReservationService.java](../inventory-service/src/main/java/com/shopflow/inventory/application/ReservationService.java): giữ, cam kết, nhả hàng
- [OutboxPublisher.java](../shop-common/src/main/java/com/shopflow/common/messaging/OutboxPublisher.java): gửi outbox lên Kafka
- [ProcessedMessages.java](../shop-common/src/main/java/com/shopflow/common/messaging/ProcessedMessages.java): chống xử lý trùng
- [ReservationServiceIT.java](../inventory-service/src/test/java/com/shopflow/inventory/application/ReservationServiceIT.java): test chạy đua, gồm `concurrentOrdersNeverOversell`
- [InventoryMessagingIT.java](../inventory-service/src/test/java/com/shopflow/inventory/messaging/InventoryMessagingIT.java): message trùng và dead letter topic

## Cách chạy lại

Chạy ở thư mục gốc, bằng JDK 21, MariaDB đang chạy. Dừng 4 service trước nếu đang chạy.

```bash
mvn -pl inventory-service -am verify -Dtest=NONE -Dit.test='ReservationServiceIT,ReservationLifecycleIT,InventoryMessagingIT' -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false
```

## Kết quả

- 44 lượt test đạt, 0 lỗi (gồm các test lặp nhiều lần cho cuộc đua thanh toán với hết hạn).
- 40 đơn cùng tranh 10 sản phẩm: đúng 10 đơn giữ được, 30 đơn bị từ chối.
- 16 lệnh trùng của một đơn chỉ giữ hàng một lần.
- Luồng thật: đơn đi `PENDING` → `RESERVED` → `PAID`, gửi lại cùng `Idempotency-Key` không tạo đơn thứ hai.

## Bằng chứng

[Kết quả test](logs/task-01-tests.txt)

[Luồng đặt hàng thật](logs/task-01-order-flow.txt)
