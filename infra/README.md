# Infrastructure Setup for Movie Platform

Thư mục này chứa toàn bộ cấu hình để khởi chạy Infrastructure cho Movie Platform sử dụng **Docker Compose**.

Các thành phần được triển khai bao gồm:
1. **PostgreSQL 16**: Chứa các database cho từng microservice.
2. **Zookeeper 7.6.1 & Kafka 7.6.1**: Message Broker cho event-driven architecture.
3. **Kafka UI**: Giao diện web quản lý Kafka.
4. **Redis 7**: Cache server.
5. **Neo4j 5**: Graph Database phục vụ Graph RAG Recommendation (tích hợp APOC plugin).
6. **Recommendation Backend**: FastAPI service cho LightGCN + GraphRAG recommendation.
7. **Prometheus + Grafana**: Observability starter cho recommendation backend.

---

## 1. Yêu cầu hệ thống

- Đảm bảo **Docker** và **Docker Compose** đã được cài đặt và đang chạy.
  - Nếu bạn dùng Windows/Mac, hãy bật ứng dụng **Docker Desktop**.
  - Đảm bảo biểu tượng con cá voi ở khay hệ thống hiển thị trạng thái màu xanh (Running).

---

## 2. Các lệnh khởi chạy & quản lý cơ bản

### Chạy toàn bộ Infrastructure
Di chuyển vào thư mục `infra` và chạy lệnh sau (chạy ngầm - background):
```bash
docker compose up -d
```

### Xem danh sách các container đang chạy
```bash
docker ps
```

### Dừng toàn bộ Infrastructure (Không mất data)
```bash
docker compose down
```

### Dừng và XÓA SẠCH toàn bộ Data (Reset sạch)
> **Lưu ý**: Lệnh này sẽ xóa toàn bộ database trong PostgreSQL, dữ liệu Kafka, Redis và Neo4j vì nó sẽ xóa cả các Volumes.
```bash
docker compose down -v
```
Sau đó bạn có thể chạy lại `docker compose up -d` để khởi tạo lại từ đầu.

---

## 3. PostgreSQL

PostgreSQL container (`movie_postgres`) sẽ tự động chạy file script trong `postgres/init/` ở lần đầu tiên khởi tạo (khi chưa có volume data) để tạo ra các Database sau:
- `movie_iam_db`
- `movie_user_db`
- `movie_movie_db`
- `movie_interaction_db`
- `movie_rating_db`
- `movie_recommendation_db`

**Thông tin kết nối (Từ Spring Boot ngoài Docker hoặc Tool như DBeaver, DataGrip):**
- **Host**: `localhost`
- **Port**: `5432`
- **Username**: `postgres`
- **Password**: `12345`

---

## 4. Kafka & Zookeeper

Hệ thống sử dụng container `movie_kafka_init` để tự động tạo các topic cần thiết khi khởi động.
Kafka được cấu hình mở port `9092` cho kết nối từ ngoài Docker (ví dụ chạy Spring Boot trên IDE) và `29092` cho kết nối giữa các container trong cùng mạng Docker.

### Xem log của Kafka
```bash
docker logs movie_kafka
```

### Xem danh sách Kafka Topics
Để kiểm tra xem các topics đã được tạo thành công hay chưa, chạy lệnh:
```bash
docker exec -it movie_kafka kafka-topics --bootstrap-server localhost:9092 --list
```

### Tạo Topic thủ công (Nếu cần)
Bạn có thể chạy script đã được cung cấp:
```bash
./kafka/create-topics.sh
```
Hoặc dùng lệnh sau trực tiếp:
```bash
docker exec -it movie_kafka kafka-topics --create --if-not-exists --bootstrap-server localhost:9092 --partitions 1 --replication-factor 1 --topic <ten-topic>
```

---

## 5. Truy cập các Web UI

### Kafka UI
Truy cập qua trình duyệt để quản lý Cluster, Broker, Topics, Messages của Kafka.
- **URL**: [http://localhost:8088](http://localhost:8088)

### Neo4j Browser
Truy cập giao diện quản trị của Neo4j Graph Database.
- **URL**: [http://localhost:7474](http://localhost:7474)
- **Username mặc định**: `neo4j`
- **Password**: `movie123456`

### Recommendation Backend
FastAPI recommendation service chạy cùng Postgres/Redis trong compose.
- **URL**: [http://localhost:8001](http://localhost:8001)
- **Docs**: [http://localhost:8001/docs](http://localhost:8001/docs)
- **Readiness**: [http://localhost:8001/readyz](http://localhost:8001/readyz)
- **Metrics**: [http://localhost:8001/metrics](http://localhost:8001/metrics)

### Prometheus / Grafana
- **Prometheus**: [http://localhost:9090](http://localhost:9090)
- **Grafana**: [http://localhost:3001](http://localhost:3001)
