# MSS301 - Movie Recommendation System

Microservices movie platform with Keycloak OIDC, Spring Boot backend, and FastAPI recommendation engine.

## System Architecture

| Service | Port | Role |
|---------|------|------|
| `api-gateway` | 8080 | JWT enforcement, routing, CORS |
| `core-service` | 8081 (internal) | Catalog, profiles, admin movies, stream proxy |
| `identity-service` | 8083 | User registration lifecycle + Kafka events |
| `keycloak` | 8082 | Identity Provider (OIDC) |
| `discovery-server` | 8761 | Eureka service registry |
| `recommendation-service` | 8000 | LightGCN recommendations |

### Auth model (production)

- **Login**: Frontend → Keycloak OIDC (Auth Code + PKCE) via Auth.js
- **API calls**: Bearer JWT validated at API Gateway (JWK)
- **Register**: `POST /api/identity/register` → Keycloak Admin API + `user.registered` Kafka event
- **Admin**: Requires `ADMIN` realm role

### Infrastructure

- PostgreSQL, Redis, Kafka (KRaft), Grafana + Prometheus + Loki

---

## Quick Start (Docker)

```bash
cp .env.example .env
docker compose up -d
```

### Frontend

```bash
cd ../MSS301-MovieRecomendSystem-FE
cp .env.local.example .env.local
pnpm install && pnpm dev
```

Set `AUTH_KEYCLOAK_ISSUER=http://localhost:8082/realms/lauphim-realm` in `.env.local`.

### Test users (Keycloak realm import)

| Email | Password | Role |
|-------|----------|------|
| admin@lauphim.com | admin123 | ADMIN |
| user@lauphim.com | user123 | USER |

---

## API Documentation

- Gateway Swagger: http://localhost:8080/swagger-ui.html
- Recommendation: http://localhost:8000/docs

---

## Example API flows

### Register (public)

```bash
curl -X POST http://localhost:8080/api/identity/register \
  -H "Content-Type: application/json" \
  -d '{"email":"new@example.com","password":"password123","fullName":"New User"}'
```

### Authenticated request

Obtain access token via Keycloak OIDC (or FE login), then:

```bash
curl http://localhost:8080/api/users/me \
  -H "Authorization: Bearer <ACCESS_TOKEN>"
```

---

## Hybrid local development

```bash
docker compose -f docker-compose.infra.yml up -d
```

Start services in order: discovery-server → identity-service → core-service → api-gateway → recommendation-service.

```bash
mvn -pl discovery-server spring-boot:run
mvn -pl identity-service spring-boot:run
mvn -pl core-service spring-boot:run
mvn -pl api-gateway spring-boot:run
```
