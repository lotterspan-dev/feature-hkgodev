# Task 4: Ghi nhật ký thao tác và đo thời gian

**Skill:** Spring AOP

## Bài toán

Cần biết ai đã làm gì và use case nào chạy chậm, mà không chèn code log vào từng hàm nghiệp vụ.

## Nội dung thực hiện

1. Annotation `@Audited` và `AuditAspect` (`@Around`) ghi bảng `audit_events` trong cùng transaction nghiệp vụ. Nghiệp vụ rollback thì dòng nhật ký cũng mất.
2. `TimingAspect` cảnh báo use case ở tầng `application` chạy quá 200 ms.
3. `ReactiveAuditAspect` làm việc tương tự cho catalog-service (WebFlux), nơi giao dịch và người dùng nằm trong Reactor context.

## Link code

- [AuditAspect.java](../shop-common/src/main/java/com/shopflow/common/audit/AuditAspect.java): nhật ký cho các service servlet
- [TimingAspect.java](../shop-common/src/main/java/com/shopflow/common/audit/TimingAspect.java): đo thời gian
- [ReactiveAuditAspect.java](../catalog-service/src/main/java/com/shopflow/catalog/infrastructure/audit/ReactiveAuditAspect.java): nhật ký cho catalog
- [CheckoutIT.java](../order-service/src/test/java/com/shopflow/order/application/CheckoutIT.java): kiểm dòng audit của đơn hàng
- [CatalogIT.java](../catalog-service/src/test/java/com/shopflow/catalog/api/CatalogIT.java): thao tác lỗi không để lại dòng audit

## Cách chạy lại

Chạy ở thư mục gốc, bằng JDK 21, MariaDB đang chạy. Dừng 4 service trước nếu đang chạy.

```bash
mvn -pl order-service -am verify -Dtest=NONE -Dit.test=CheckoutIT -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false
mvn -pl catalog-service -am verify -Dtest=NONE -Dit.test=CatalogIT -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false
```

## Kết quả

- 12 test đạt, 0 lỗi.
- Màn Nhật ký hiện các dòng `ORDER_CHECKOUT`, `ORDER_PAY` kèm người thực hiện.
- Trong log, request gửi lại cùng `Idempotency-Key` có `resourceId=null` và không tạo thêm dòng nhật ký.
- Cùng một `correlationId` đi từ order-service sang inventory-service.
- `TimingAspect` chưa có test riêng, bằng chứng là các dòng `slow use case` trong log.

## Bằng chứng

[Kết quả test](logs/task-04-tests.txt)

[Log của hai aspect](logs/task-04-aop-log.txt)

![Màn nhật ký thao tác](images/task-04-audit.png)
