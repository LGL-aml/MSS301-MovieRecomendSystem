# MSS301 - Movie Recommendation System

This project is a microservices-based Movie Platform incorporating an advanced recommendation engine (FastAPI) and core backend services built with Spring Boot.

## 🏗 System Architecture

The platform consists of the following services:

1. **`api-gateway` (Port 8080)**: Spring Cloud Gateway routing requests to underlying services and handling CORS.
2. **`core-service` (Port 8081)**: Business logic, movie catalog, and user profile management.
3. **`iam-service` (Port 8082)**: Authentication, registration, and JWT token management.
4. **`discovery-server` (Port 8761)**: Netflix Eureka for service registry.
5. **`recommendation-service` (Port 8000)**: Python FastAPI backend for LightGCN + GraphRAG movie recommendations.

### ⚙️ Infrastructure Dependencies
- **PostgreSQL**: Relational database (`moviedb`) for IAM and Core service.
- **MongoDB**: NoSQL database for flexible movie data storage.
- **Redis**: Caching and Rate-limiting.
- **Kafka**: Message broker (KRaft mode) for event-driven communication (e.g. `user.registered`).
- **Prometheus & Grafana**: Metrics and observability.

---

## 🚀 How to Run

### Method 1: Run Everything using Docker Compose (Recommended)
You can spin up the entire platform (Infrastructure + Microservices) with a single command.

```bash
# Start all containers in detached mode
docker-compose up -d

# Check logs of a specific service
docker-compose logs -f api-gateway
```

### Method 2: Hybrid Mode (Local Development)
If you want to run the infrastructure via Docker but run the Java/Python microservices locally in your IDE for development/debugging:

**1. Start the Infrastructure ONLY**
```bash
docker-compose -f docker-compose.infra.yml up -d
```
*This will spin up PostgreSQL, MongoDB, Redis, Kafka, Prometheus, and Grafana on your local ports.*

**2. Start the Microservices Locally**
You can run these via your IDE or using Maven commands (run them in order):

1. **Discovery Server:**
   ```bash
   cd discovery-server && ./mvnw spring-boot:run
   ```
2. **IAM Service:**
   ```bash
   cd iam-service && ./mvnw spring-boot:run
   ```
3. **Core Service:**
   ```bash
   cd core-service && ./mvnw spring-boot:run
   ```
4. **API Gateway:**
   ```bash
   cd api-gateway && ./mvnw spring-boot:run
   ```
5. **Recommendation Service (Python):**
   ```bash
   cd recommendation_backend
   python -m venv .venv
   source .venv/bin/activate
   pip install -e ".[dev]"
   cp .env.example .env
   uvicorn app.main:app --reload --port 8000
   ```

---

## 📖 API Documentation (Swagger / OpenAPI)

Once the services are running, you can explore and test the APIs using the Swagger UI:

- **API Gateway (Aggregated UI)**: [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html) *(Select `iam-service` or `core-service` from the top right dropdown)*
- **IAM Service (Direct)**: [http://localhost:8082/swagger-ui.html](http://localhost:8082/swagger-ui.html)
- **Core Service (Direct)**: [http://localhost:8081/swagger-ui.html](http://localhost:8081/swagger-ui.html)
- **Recommendation Service**: [http://localhost:8000/docs](http://localhost:8000/docs)

---

## 🧪 Postman / cURL Test Cases

Here are some test cases to verify the end-to-end flow.

### 1. Register User (Routed to IAM Service)
Registers a new user. The IAM service will publish a Kafka event (`user.registered`) which `core-service` listens to in order to create a User Profile.

**Request:**
```bash
curl -X POST http://localhost:8080/api/iam/auth/register \
-H "Content-Type: application/json" \
-d '{
  "email": "johndoe@example.com",
  "password": "password123",
  "fullName": "John Doe"
}'
```

### 2. Login (Routed to IAM Service)
Authenticate and receive your JWT tokens.

**Request:**
```bash
curl -X POST http://localhost:8080/api/iam/auth/login \
-H "Content-Type: application/json" \
-d '{
  "email": "johndoe@example.com",
  "password": "password123"
}'
```
*Extract the `accessToken` from the response for the next step.*

### 3. Get My Profile (Routed to Core Service)
Fetch your user profile from the core service.

**Request:**
```bash
# Replace <ACCESS_TOKEN> with the token obtained from login
curl -X GET http://localhost:8080/api/users/me \
-H "Authorization: Bearer <ACCESS_TOKEN>"
```

### 4. Update Profile (Routed to Core Service)
Update your profile information.

**Request:**
```bash
# Replace <ACCOUNT_ID> and <ACCESS_TOKEN> appropriately
curl -X PUT http://localhost:8080/api/users/<ACCOUNT_ID> \
-H "Authorization: Bearer <ACCESS_TOKEN>" \
-H "Content-Type: application/json" \
-d '{
  "fullName": "Johnathan Doe",
  "avatarUrl": "https://example.com/avatar/johndoe.jpg",
  "bio": "I love Sci-Fi movies!",
  "phone": "0123456789",
  "dateOfBirth": "1990-01-01",
  "gender": "MALE"
}'
```

---

## 📊 Recommendation Backend Details

The Python FastAPI recommender service is an integral part of the platform, providing LightGCN & GraphRAG-based movie recommendations.

It includes:
- Redis-backed cache & rate limiting
- Postgres-backed knowledge graph tables
- Online feedback logging
- Prometheus metrics (`/metrics`)
- Grafana alerting assets

### Key Endpoints:
```http
GET /recommendations/home?user_id=u123&limit=20
GET /recommendations/trending?limit=20
GET /recommendations/similar?movie_id=m1&limit=20
POST /recommendations/rerank
POST /recommendations/feedback
GET /metrics
GET /readyz
```
