# Task 3: Đăng nhập JWT RS256 và phân quyền

**Skill:** Spring Security

## Bài toán

Bốn service độc lập phải cùng tin một danh tính mà không chia sẻ khóa bí mật và không gọi lại identity ở mỗi request.

## Nội dung thực hiện

1. identity-service ký JWT bằng RS256 và công bố khóa công khai ở `/.well-known/jwks.json`.
2. Các service còn lại là OAuth2 resource server, tự xác minh token bằng JWKS.
3. Phân quyền theo vai trò `ADMIN` và `CUSTOMER` trên từng đường dẫn.
4. Lỗi 401 và 403 trả theo `application/problem+json` kèm mã tra cứu.
5. Đơn không thuộc người gọi trả 404, không tiết lộ là đơn có tồn tại.

## Link code

- [SecurityConfiguration.java](../identity-service/src/main/java/com/shopflow/identity/infrastructure/security/SecurityConfiguration.java): phát hành và ký token
- [SecurityConfiguration.java](../order-service/src/main/java/com/shopflow/order/infrastructure/security/SecurityConfiguration.java): resource server và ma trận quyền
- [IdentityIT.java](../identity-service/src/test/java/com/shopflow/identity/application/IdentityIT.java): đăng ký, đăng nhập, token ký bằng khóa lạ
- [StockAdminControllerTest.java](../inventory-service/src/test/java/com/shopflow/inventory/api/StockAdminControllerTest.java): phân quyền API kho

## Cách chạy lại

Chạy ở thư mục gốc, bằng JDK 21, MariaDB đang chạy. Dừng 4 service trước nếu đang chạy.

```bash
mvn -pl identity-service -am verify -Dtest=NONE -Dit.test=IdentityIT -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false
mvn -pl inventory-service -am test -Dtest=StockAdminControllerTest -Dsurefire.failIfNoSpecifiedTests=false
```

## Kết quả

- 14 test đạt, 0 lỗi.
- Trên hệ thống đang chạy: không có token trả 401, `CUSTOMER` vào API quản trị trả 403, token bị sửa trả 401, `ADMIN` trả 200.

## Bằng chứng

[Kết quả test](logs/task-03-tests.txt)

[Request và response thật](logs/task-03-http.txt)
