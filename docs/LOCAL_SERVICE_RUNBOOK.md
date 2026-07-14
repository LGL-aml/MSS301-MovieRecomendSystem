# Local Service Runbook

## 1. Chuẩn bị môi trường

Sao chép `.env.example` thành `.env`, sau đó điền tối thiểu các biến database/Keycloak và một token nội bộ giống nhau cho:

```dotenv
RECOMMENDER_API_TOKEN=replace-with-a-long-random-token
RECOMMENDER_AUTH_ENABLED=false
```

`RECOMMENDER_AUTH_ENABLED=false` phù hợp cho local dev vì recommendation endpoint dành cho user đi qua Gateway. Không dùng cấu hình này để công khai service trực tiếp ra Internet.

## 2. Khởi động

Toàn bộ stack:

```bash
docker compose up -d --build
docker compose ps
```

Chỉ hạ tầng, khi chạy Spring/FastAPI từ IDE:

```bash
docker compose -f docker-compose.infra.yml up -d
```

Nếu dùng PowerShell scripts có sẵn:

```powershell
.\stop-local-services.ps1
.\start-local-services.ps1
```

Các cổng chính:

- `8761`: discovery-server
- `8080`: api-gateway
- `8081`: core-service
- `8082`: Keycloak
- `8083`: identity-service (container port `8082`)
- `8000`: recommendation-service
- `3000`: frontend khi chạy Next.js local
- `3002`: Grafana

## 3. Health check nhanh

```bash
curl -fsS http://localhost:8761/eureka/apps -H 'Accept: application/json'
curl -fsS http://localhost:8080/actuator/health
curl -fsS http://localhost:8000/health
```

Khi nhiều request `/api/proxy/...` trả `503`, kiểm tra Eureka trước: thường gateway không tìm thấy một service đã dừng hoặc chưa đăng ký.

## 4. Luồng P0/P1 cần smoke test

1. Đăng ký/đăng nhập, mở catalog local và tìm kiếm phim.
2. Mở chi tiết phim; user đăng nhập phải tạo được `view_detail`.
3. Phát một episode hợp lệ; stream token chỉ được cấp từ `episodeId`, không từ URL tùy ý.
4. Xem qua 50% và 90%; tải lại trang để xác minh resume và milestone không bị phát trùng.
5. Thêm/xóa favorite ở chi tiết và trang `/my-list`.
6. Tạo, sửa, xóa rating 1–5 và kiểm tra average/count.
7. Kiểm tra `/recommendations/trending?window_days=7` và recommendation home có fallback catalog local.

Database migration của recommendation chạy tự động bằng `alembic upgrade head` trong container trước khi Uvicorn khởi động.

## 5. Bộ kiểm tra tái hiện

```bash
mvn test
docker compose config -q
docker compose -f docker-compose.infra.yml config -q
```

```bash
cd recommendation_backend
python3.12 -m venv .venv
.venv/bin/pip install -e '.[dev]'
.venv/bin/pytest -q
.venv/bin/ruff check app tests
```

Trong repo frontend:

```bash
npm run lint
npm run build
```

Lỗi `getImageNode` từ `onboarding.js` trong browser console không thuộc LauPhim; đó thường là script/extension được chèn vào page context.
