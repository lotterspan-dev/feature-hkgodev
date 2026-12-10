# ShopFlow

Hệ thống bán hàng gồm 4 microservice Java 21 / Spring Boot 4.2. Hệ thống quản lý sản phẩm, tồn kho và vòng đời đơn hàng, và xử lý hai bài toán chính:
- không bán quá số hàng trong kho;
- không mất tiền hay hàng khi một service lỗi giữa chừng.

```
Trình duyệt ── web-ui (Vite dev server, proxy /api/v1)
                 ├── identity-service  :8081  đăng ký, đăng nhập, JWT RS256, JWKS
                 ├── catalog-service   :8082  WebFlux + R2DBC: sản phẩm, giá, stock_view, SSE
                 ├── inventory-service :8083  nguồn sự thật tồn kho: giữ / cam kết / nhả
                 └── order-service     :8084  đơn hàng, giá, khuyến mãi, thanh toán giả lập, saga
order ⇄ inventory ⇄ catalog qua Kafka (outbox + consumer idempotent); mỗi service một database MariaDB.
```

## Skill đã áp dụng

5 task chính, mỗi task một skill khác nhau trong danh sách Phase 1. Chi tiết, cách chạy lại và bằng chứng của từng task nằm ở [evidence/](evidence/README.md).

### Task 1: Chống bán quá tồn kho. Skill: Database Consistency

- **Bài toán:** nhiều đơn cùng mua một lượng hàng có hạn; Kafka có thể giao một message nhiều lần.
- **Cách áp dụng:** giữ hàng bằng một câu `UPDATE ... WHERE on_hand - reserved >= ?`; khóa theo `variant_id` tăng dần để tránh deadlock; ghi dữ liệu và outbox trong cùng transaction; consumer chống trùng bằng `processed_messages`.
- **Kết quả:** 40 đơn cùng tranh 10 sản phẩm thì đúng 10 đơn giữ được.
- [Chi tiết](evidence/task-01-chong-ban-qua-ton.md)

### Task 2: Khuyến mãi và thanh toán mở rộng được. Skill: Software Design Patterns

- **Bài toán:** thêm loại khuyến mãi hoặc đổi cổng thanh toán mà không sửa code đặt hàng đã chạy ổn.
- **Cách áp dụng:** Strategy và Factory cho khuyến mãi; Adapter cho cổng thanh toán; Decorator để ghi log; Observer khi đơn đổi trạng thái.
- **Kết quả:** thêm một loại khuyến mãi mới trong test mà không sửa `PricingService`.
- [Chi tiết](evidence/task-02-design-patterns.md)

### Task 3: Đăng nhập và phân quyền. Skill: Spring Security

- **Bài toán:** bốn service cùng tin một danh tính mà không chia sẻ khóa bí mật.
- **Cách áp dụng:** identity ký JWT bằng RS256 và công bố khóa công khai qua JWKS; các service khác là resource server; phân quyền `ADMIN` và `CUSTOMER`.
- **Kết quả:** không có token trả 401, sai vai trò trả 403, token bị sửa trả 401.
- [Chi tiết](evidence/task-03-spring-security.md)

### Task 4: Hết hạn giữ hàng và doanh thu ngày. Skill: Spring Batch

- **Bài toán:** nhả hàng của đơn không thanh toán; gộp doanh thu theo ngày, chạy lại không cộng đôi.
- **Cách áp dụng:** job đọc phân trang theo chunk, mỗi đơn nhả trong một transaction riêng; job doanh thu xóa rồi upsert theo `(ngày, SKU)`, có retry và skip.
- **Kết quả:** chạy lại job cho cùng một ngày, số liệu không đổi.
- [Chi tiết](evidence/task-05-spring-batch.md)

### Task 5: Catalog reactive, tồn kho cập nhật trực tiếp. Skill: Spring WebFlux

- **Bài toán:** trang sản phẩm đọc nhiều và cần thấy số còn lại thay đổi mà không tải lại.
- **Cách áp dụng:** WebFlux + R2DBC không chặn luồng; consumer reactive cập nhật `stock_view`; đẩy thay đổi qua SSE, client chậm chỉ giữ giá trị mới nhất.
- **Kết quả:** đặt một đơn thì client đang mở trang nhận ngay số còn lại mới.
- [Chi tiết](evidence/task-06-spring-webflux.md)

**Làm thêm:** [Spring AOP](evidence/task-04-spring-aop.md) (nhật ký thao tác, đo thời gian) và [Java Testing](evidence/task-07-java-testing.md) (test saga, ArchUnit).

## Công nghệ và lý do lựa chọn

| Công nghệ | Dùng để | Lý do chọn |
|---|---|---|
| Java 21 | Ngôn ngữ chính | Bản LTS; `record` cho DTO và sự kiện, `sealed interface` + `switch` buộc xử lý đủ mọi kết quả |
| Spring Boot 4.2 | Nền của 4 service | Bao trùm các skill Phase 1 (Security, Batch, AOP, WebFlux) trong một hệ sinh thái |
| Maven multi-module | Build | Chia module rõ, quản lý phiên bản ở một chỗ |
| Microservice (4 service) | Kiến trúc | Tạo ra bài toán nhất quán giữa nhiều database, là phần cần thực hành |
| Spring MVC + JPA/Hibernate | identity, inventory, order | Nghiệp vụ cần transaction, mô hình viết tuần tự dễ hiểu và dễ kiểm |
| WebFlux + R2DBC | catalog | Đọc nhiều và giữ nhiều kết nối SSE; không cần một thread cho mỗi client |
| MariaDB | Dữ liệu | Quan hệ, có transaction, khóa dòng và `SKIP LOCKED` cần cho giữ hàng và outbox |
| Flyway | Quản lý schema | Thay đổi database theo phiên bản, chạy lại được trên máy mới |
| Apache Kafka (KRaft) | Message giữa các service | Giữ message khi một service tắt, giữ thứ tự theo đơn (khóa = id), không cần ZooKeeper |
| Saga điều phối + outbox | Đặt hàng qua nhiều service | Không dùng 2PC; luồng và bước bù tập trung ở order-service nên dễ theo dõi |
| Spring Security, JWT RS256, JWKS | Xác thực | Service khác chỉ cần khóa công khai, không giữ bí mật và không gọi identity mỗi request |
| Spring Batch | Job định kỳ | Có sẵn chunk, retry, skip và lịch sử lần chạy |
| React, TypeScript, Vite, i18next | Giao diện | Kiểm kiểu lúc build, dev server proxy thay cho API gateway, đổi ngôn ngữ vi/en |
| JUnit, AssertJ, `@EmbeddedKafka`, ArchUnit | Kiểm thử | Test trên MariaDB thật thay vì H2 để đúng hành vi khóa; ArchUnit giữ quy tắc phân tầng |

Giới hạn đã chấp nhận: không dùng Docker (MariaDB và Kafka cài trực tiếp), cổng thanh toán là giả lập, web-ui giữ token ở localStorage.

## Chạy nhanh

Không dùng Docker. Cần JDK 21, Maven, Node 24, MariaDB 11.4 và Kafka (KRaft) cài trực tiếp trên máy; cách cài, tạo database, topic và biến môi trường ở [deploy/README.md](deploy/README.md).

```bash
# 4 service, mỗi service một cửa sổ (identity chạy trước): 8081 identity, 8082 catalog, 8083 inventory, 8084 order
mvn -pl identity-service spring-boot:run
# web
cd web-ui && npm ci && npm run dev      # Vite proxy /api/v1 tới 4 service
```

## Tài khoản mẫu và phân quyền

Chỉ có ở profile dev (`SPRING_PROFILES_ACTIVE=dev`). Đăng nhập ở http://localhost:5173/login.

| Email (tài khoản) | Mật khẩu | Vai trò | Được làm |
|---|---|---|---|
| `admin@shopflow.local` | `Sf-d749cf474b70A1` | `ADMIN` | Quản lý sản phẩm, tồn kho, đơn hàng (giao hàng), báo cáo, nhật ký, đổi vai trò người dùng |
| `customer1@shopflow.local` | `Sf-d749cf474b70A1` | `CUSTOMER` | Đặt hàng, thanh toán, xem và hủy đơn của mình |
| `customer2@shopflow.local` | `Sf-d749cf474b70A1` | `CUSTOMER` | Như trên; dùng để thử việc không xem được đơn của người khác (404) |

Mật khẩu chỉ để thử trên máy local, không dùng cho môi trường thật. Nó không nằm sẵn trong database. Sau khi clone, đặt biến `SHOPFLOW_DEV_SEED_PASSWORD` bằng giá trị trên (trong shell hoặc IDE; nếu ghi vào `deploy/.env` thì phải nạp file đó) cùng `SPRING_PROFILES_ACTIVE=dev` trước khi chạy identity lần đầu. Nếu database đã seed bằng mật khẩu khác thì vẫn dùng mật khẩu cũ đó, hoặc tạo lại database.

Xem sản phẩm không cần đăng nhập. Ở môi trường khác dev, `ADMIN` đầu tiên được tạo từ `SHOPFLOW_BOOTSTRAP_ADMIN_EMAIL` và `SHOPFLOW_BOOTSTRAP_ADMIN_PASSWORD`.

## Lệnh

| Lệnh | Việc |
|---|---|
| `mvn verify` | Build 6 module, unit + IT trên MariaDB cài sẵn và Kafka nhúng, ArchUnit |
| `mvn -pl order-service -am verify` | Build và test một service |
| `cd web-ui && npm ci && npm run lint && npm test && npm run build` | Lint (oxlint + `tsc`), Vitest, build SPA |

Maven phải chạy bằng JDK 21: trên Git Bash, đặt `export JAVA_HOME="C:/Program Files/Eclipse Adoptium/jdk-21.0.13.10002-hotspot"` trước.

## Cấu trúc

| Thư mục | Nội dung |
|---|---|
| `shop-contracts/` | Envelope, record lệnh và sự kiện Kafka, tên topic (chỉ dữ liệu) |
| `shop-common/` | Correlation id, problem+json, audit (`@Audited`), outbox, i18n, purge |
| `identity-service/`, `catalog-service/`, `inventory-service/`, `order-service/` | Mỗi service gồm `api` → `application` → `domain` ← `infrastructure`, phụ thuộc một chiều (ArchUnit kiểm) |
| `web-ui/` | React + TypeScript + Vite, i18next vi/en |
| `evidence/` | Bằng chứng áp dụng skill Phase 1 |
| `deploy/` | `.env.example`, hướng dẫn cài MariaDB và Kafka |

## Bảo mật

- Repo chỉ có `deploy/.env.example`.
- Không log mật khẩu, token hay dữ liệu thanh toán.
- Truy cập đơn không thuộc người gọi trả 404.
- Mỗi service tự xác minh JWT; web-ui chỉ proxy, không kiểm JWT.
