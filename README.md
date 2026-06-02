# Movie Platform Microservices

This project includes the core microservices for the Movie Platform:
1. `iam-service` (Port 8081): Authentication, registration, and JWT token management.
2. `user-service` (Port 8082): User profile management, listens to `user.registered` event from Kafka.
3. `api-gateway` (Port 8080): Routes requests to underlying microservices and handles CORS.
4. `discovery-server` (Port 8761): Netflix Eureka for service registry (Optional).
5. `recommendation_backend` (Port 8001): Production-oriented staging backend for LightGCN + GraphRAG movie recommendations.

## Prerequisites

- Java 21
- Maven
- PostgreSQL running on `localhost:5432`. Bạn cần tạo 2 database riêng biệt: `iam_db` và `user_db` với user `postgres` / password `password`.
- Kafka running on `localhost:9092`. (You can use Docker to spin one up easily).

## How to run

1. **Start Infrastructure**:
   Ensure PostgreSQL and Kafka are running. For example, using docker-compose:
   ```yaml
   # docker-compose.yml example
   version: '3'
   services:
     db:
       image: postgres:15
       environment:
         POSTGRES_USER: postgres
         POSTGRES_PASSWORD: password
         # Lưu ý: docker image postgres mặc định chỉ tạo 1 DB qua biến môi trường (POSTGRES_DB). 
         # Bạn có thể dùng 1 db mặc định và chạy script để tạo thêm, hoặc vào psql tạo `iam_db` và `user_db` thủ công.
       ports:
         - "5432:5432"
     zookeeper:
       image: confluentinc/cp-zookeeper:latest
       environment:
         ZOOKEEPER_CLIENT_PORT: 2181
       ports:
         - "2181:2181"
     kafka:
       image: confluentinc/cp-kafka:latest
       depends_on:
         - zookeeper
       ports:
         - "9092:9092"
       environment:
         KAFKA_BROKER_ID: 1
         KAFKA_ZOOKEEPER_CONNECT: zookeeper:2181
         KAFKA_ADVERTISED_LISTENERS: PLAINTEXT://localhost:9092
         KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR: 1
   ```

2. **Start Services (In order)**:
   - `iam-service`: `cd iam-service && ./mvnw spring-boot:run`
   - `user-service`: `cd user-service && ./mvnw spring-boot:run`
   - `api-gateway`: `cd api-gateway && ./mvnw spring-boot:run`
   - `recommendation_backend`: `cd recommendation_backend && uvicorn app.main:app --reload --port 8001`

## Recommendation Backend

The Python FastAPI recommender service has been ported into this backend
monorepo under `recommendation_backend/`.

Current claim: **production-oriented staging backend**, not production-ready.
It includes Redis-capable cache/rate limit, Postgres-backed knowledge graph
tables, model promote/rollback CLI, online feedback logging, Prometheus metrics,
Locust load-test scaffolding, and Grafana/alerting assets. It still needs a real
staging deployment, p95/p99 load-test report, and verified observability before
any production-ready claim.

Local run:

```bash
cd recommendation_backend
python -m venv .venv
source .venv/bin/activate
pip install -e ".[dev]"
cp .env.example .env
uvicorn app.main:app --reload --port 8001
```

Infra run:

```bash
cd infra
docker compose up -d postgres redis recommendation-backend prometheus grafana
```

Main endpoints:

```http
GET /recommendations/home?user_id=u123&limit=20
GET /recommendations/trending?limit=20
GET /recommendations/similar?movie_id=m1&limit=20
POST /recommendations/rerank
POST /recommendations/feedback
GET /metrics
GET /readyz
```

## Swagger / OpenAPI Docs

- **API Gateway Aggregated UI**: `http://localhost:8080/swagger-ui.html`
- **IAM Service**: `http://localhost:8081/swagger-ui.html`
- **User Service**: `http://localhost:8082/swagger-ui.html`

---

## Postman / cURL Test Cases

Dưới đây là các test case chi tiết bằng `cURL`, kèm theo request body và expected response.

### 1. Register User (IAM Service)
Tạo tài khoản mới. Service sẽ sinh Kafka event để `user-service` tạo profile.

**cURL command**:
```bash
curl -X POST http://localhost:8080/api/iam/auth/register \
-H "Content-Type: application/json" \
-d '{
  "email": "johndoe@example.com",
  "password": "password123",
  "fullName": "John Doe"
}'
```

**Expected Response (201 Created)**:
```json
{
  "success": true,
  "message": "User registered successfully",
  "data": {
    "accountId": "a1b2c3d4-e5f6-7890-1234-567890abcdef",
    "email": "johndoe@example.com",
    "fullName": "John Doe",
    "status": "ACTIVE"
  }
}
```

### 2. Login (IAM Service)
Đăng nhập để lấy Access Token và Refresh Token.

**cURL command**:
```bash
curl -X POST http://localhost:8080/api/iam/auth/login \
-H "Content-Type: application/json" \
-d '{
  "email": "johndoe@example.com",
  "password": "password123"
}'
```

**Expected Response (200 OK)**:
```json
{
  "success": true,
  "message": "Login successful",
  "data": {
    "accessToken": "eyJhbGciOiJIUzI1NiJ9.eyJyb2xlcyI... (token value)",
    "refreshToken": "eyJhbGciOiJIUzI1NiJ9.eyJyb2xlcyI... (token value)",
    "tokenType": "Bearer",
    "expiresIn": 3600000,
    "accountId": "a1b2c3d4-e5f6-7890-1234-567890abcdef",
    "email": "johndoe@example.com",
    "roles": ["USER"]
  }
}
```

### 3. Get My Profile (User Service)
Lấy thông tin profile của user đang đăng nhập.

**Lưu ý**: Hãy thay `<ACCESS_TOKEN>` bằng `accessToken` bạn nhận được ở bước Login.

**cURL command**:
```bash
curl -X GET http://localhost:8080/api/users/me \
-H "Authorization: Bearer <ACCESS_TOKEN>"
```

**Expected Response (200 OK)**:
```json
{
  "success": true,
  "message": "Success",
  "data": {
    "id": "f5d6e7a8-b9c0-1234-5678-90abcdef1234",
    "accountId": "a1b2c3d4-e5f6-7890-1234-567890abcdef",
    "email": "johndoe@example.com",
    "fullName": "John Doe",
    "avatarUrl": null,
    "bio": null,
    "phone": null,
    "dateOfBirth": null,
    "gender": "UNKNOWN",
    "status": "ACTIVE",
    "createdAt": "2026-06-02T10:00:00",
    "updatedAt": "2026-06-02T10:00:00"
  }
}
```

### 4. Update Profile (User Service)
Cập nhật thông tin chi tiết cho profile (avatar, bio, phone, gender, v.v...).

**cURL command**:
```bash
curl -X PUT http://localhost:8080/api/users/a1b2c3d4-e5f6-7890-1234-567890abcdef \
-H "Authorization: Bearer <ACCESS_TOKEN>" \
-H "Content-Type: application/json" \
-d '{
  "fullName": "Johnathan Doe",
  "avatarUrl": "https://example.com/avatar/johndoe.jpg",
  "bio": "I am a movie lover",
  "phone": "0123456789",
  "dateOfBirth": "1990-01-01",
  "gender": "MALE"
}'
```

**Expected Response (200 OK)**:
```json
{
  "success": true,
  "message": "Profile updated successfully",
  "data": {
    "id": "f5d6e7a8-b9c0-1234-5678-90abcdef1234",
    "accountId": "a1b2c3d4-e5f6-7890-1234-567890abcdef",
    "email": "johndoe@example.com",
    "fullName": "Johnathan Doe",
    "avatarUrl": "https://example.com/avatar/johndoe.jpg",
    "bio": "I am a movie lover",
    "phone": "0123456789",
    "dateOfBirth": "1990-01-01",
    "gender": "MALE",
    "status": "ACTIVE",
    "createdAt": "2026-06-02T10:00:00",
    "updatedAt": "2026-06-02T10:05:00"
  }
}
```

### 5. Validation Error Test (IAM Service)
Test trường hợp gọi API đăng ký nhưng thiếu field bắt buộc (email sai định dạng).

**cURL command**:
```bash
curl -X POST http://localhost:8080/api/iam/auth/register \
-H "Content-Type: application/json" \
-d '{
  "email": "invalid-email",
  "password": "123",
  "fullName": ""
}'
```

**Expected Response (400 Bad Request)**:
```json
{
  "success": false,
  "message": "{password=Password must be at least 6 characters, email=Email is not valid, fullName=Full name is required}",
  "data": null
}
```
