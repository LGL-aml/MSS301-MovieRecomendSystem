# Infrastructure — MSS301 Movie Platform

Thư mục này chứa các config file tĩnh cho infrastructure. Việc khởi chạy được quản lý bởi **docker-compose.yml** ở root.

## Nội dung

```
infra/
├── postgres/
│   └── init/
│       └── 01-init-databases.sql   ← Tạo databases khi Postgres khởi động lần đầu
├── prometheus/
│   └── prometheus.yml              ← Cấu hình scrape targets cho tất cả services
└── README.md
```

## Cách chạy

```bash
# Chạy toàn bộ (infra + services)
docker-compose up -d

# Chỉ chạy infra khi dev bằng IDE
docker-compose -f docker-compose.infra.yml up -d
```

## Services & Ports

| Service | Port | Ghi chú |
|---------|------|---------|
| PostgreSQL | 5432 | DB chính |
| Redis | 6379 | Cache |
| Kafka (KRaft) | 9092 | Message broker |
| Kafka UI | 8090 | Web dashboard xem messages |
| Prometheus | 9090 | Metrics collection |
| Loki | 3100 | Log storage |
| Grafana | 3002 | Dashboard |
| discovery-server | 8761 | Eureka |
| api-gateway | 8080 | Entry point |
| Keycloak | 8082 | OIDC identity provider |
| identity-service | 8083 | Registration and account lifecycle |
| core-service | 8081 | Business logic |
| recommendation-service | 8000 | FastAPI AI |

## Kafka Topics (tự động tạo khi khởi động)

- `user.registered`
- `movie.clicked`
- `movie.watched`
- `movie.rated`
- `recommendation.generated`
