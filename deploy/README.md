# deploy/

Dự án không dùng Docker. MariaDB và Kafka được cài trực tiếp trên máy, 4 service chạy bằng Maven hoặc IDE, web-ui chạy bằng `npm run dev`. `deploy/` chỉ còn `.env.example`.

## Cài đặt

### MariaDB 11.4 (cổng 3306)
- Cấu hình server (`my.ini`) nên đặt `character-set-server=utf8mb4`, `collation-server=utf8mb4_uca1400_ai_ci`. Múi giờ và mức cô lập READ COMMITTED (cần cho việc giữ hàng bằng UPDATE có điều kiện) do chính service đặt qua Hikari, không cần sửa server.
- 4 database, mỗi service một database, cùng bảng mã utf8mb4 / `utf8mb4_uca1400_ai_ci`: `identity_db`, `catalog_db`, `inventory_db`, `order_db`.
- Đang dùng tài khoản `root` ở cổng **3307** cho cả 4 service, khai báo trong `<service>/src/main/resources/application-local.yml` (file này **không commit**, đã có trong `.gitignore`; `application.yml` tự nạp nếu có). Test tích hợp cũng đọc kết nối từ file này. Muốn dùng user riêng thì sửa file đó, hoặc đặt `IDENTITY_DB_PASSWORD`... như `application.yml` mặc định (user `<service>_svc`, cổng 3306).
- Đã tạo sẵn 4 database. Flyway tự tạo bảng khi service khởi động lần đầu.

### Kafka 4.x, chế độ KRaft, 1 node (cổng 9092)
- Tắt tự tạo topic (`auto.create.topics.enable=false`) và tạo tay 3 topic chính cùng 3 topic lỗi: `inventory.commands`, `inventory.events`, `order.events`, và `<tên>.DLT` cho từng topic. Tên topic ở `shop-contracts/.../Topics.java`.
- Service đọc địa chỉ broker từ `KAFKA_BOOTSTRAP_SERVERS` (mặc định `localhost:9092`).
- Đã cài Kafka 4.2.2 (bản `kafka_2.13`) tại `C:\kafka`, dữ liệu ở `C:\kafka\data`, `server.properties` đặt `log.dirs=C:/kafka/data` và `auto.create.topics.enable=false`. Đã tạo đủ 6 topic.
- Chạy broker (JDK 21). Script `.bat` của Kafka gọi `wmic` (Windows 11 mới không còn), nên phải đặt sẵn `KAFKA_HEAP_OPTS` để bỏ qua bước đó:
  `set KAFKA_HEAP_OPTS=-Xmx1G -Xms1G` rồi `C:\kafka\bin\windows\kafka-server-start.bat C:\kafka\config\server.properties`. Dừng bằng Ctrl+C (`kafka-server-stop.bat` cũng dùng `wmic` nên không chạy được).
- Cài lại từ đầu: giải nén, `kafka-storage.bat random-uuid`, rồi `kafka-storage.bat format --standalone -t <uuid> -c config\server.properties`.

## Chạy 4 service

Mỗi service một cửa sổ, JDK 21: `mvn -pl identity-service spring-boot:run`, rồi catalog, inventory, order. Cổng: identity 8081, catalog 8082, inventory 8083, order 8084. identity phải lên trước vì các service khác lấy khóa công khai từ `http://localhost:8081/.well-known/jwks.json`.

Biến môi trường (copy `.env.example` thành `.env`, không commit, rồi nạp vào shell hoặc IDE): mật khẩu 4 database, `SHOPFLOW_BOOTSTRAP_ADMIN_EMAIL`, `SHOPFLOW_BOOTSTRAP_ADMIN_PASSWORD` (tạo ADMIN lần đầu), `SHOPFLOW_JWT_PRIVATE_KEY` (khóa RSA 2048 PKCS#8, base64 một dòng, chỉ identity cần).

Web: `cd web-ui && npm run dev`. Vite proxy `/api/v1/**` tới 4 service.

## Dữ liệu mẫu (profile dev)

Đặt `SPRING_PROFILES_ACTIVE=dev`. Flyway áp thêm `db/dev-data/V100__seed.sql` (3 danh mục, 100 sản phẩm, 500 biến thể, tồn kho, mã SALE10/BULK3/EXPIRED20). identity cần thêm `SHOPFLOW_DEV_SEED_PASSWORD` (≥ 8 ký tự) để tạo `admin@shopflow.local`, `customer1@shopflow.local`, `customer2@shopflow.local`; thiếu thì identity không khởi động ở profile dev.

## Test

- IT dùng MariaDB trên máy: mỗi Spring context tạo một schema riêng (`<service>_it_<ngẫu nhiên>`) và xóa khi JVM thoát. Kết nối bằng `TEST_DB_HOST` (localhost), `TEST_DB_PORT` (3306), `TEST_DB_USER` (root), `TEST_DB_PASSWORD` (rỗng); tài khoản cần quyền tạo và xóa database.
- Kafka trong test là broker nhúng trong JVM (`@EmbeddedKafka`), không cần Kafka cài sẵn.
