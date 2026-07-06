# Build từ root context của monorepo
# docker build -f api-gateway/Dockerfile -t api-gateway .

# ================================
# Stage 1: Build JAR
# ================================
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace

# Cache Maven dependencies trước (chỉ copy pom files)
COPY pom.xml ./
COPY api-gateway/pom.xml api-gateway/
COPY discovery-server/pom.xml discovery-server/
COPY identity-service/pom.xml identity-service/
COPY core-service/pom.xml core-service/

RUN apk add --no-cache maven && \
    mvn dependency:go-offline -pl api-gateway -am -q 2>/dev/null || true

# Copy source và build chỉ module api-gateway
COPY api-gateway/src api-gateway/src

RUN mvn package -pl api-gateway -am -DskipTests -q

# ================================
# Stage 2: Runtime Image
# ================================
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

# Download OpenTelemetry Javaagent for distributed tracing
RUN apk add --no-cache wget && \
    mkdir -p /opt && \
    wget -O /opt/opentelemetry-javaagent.jar https://github.com/open-telemetry/opentelemetry-java-instrumentation/releases/download/v2.4.0/opentelemetry-javaagent.jar

# Non-root user để bảo mật
RUN addgroup -S spring && adduser -S spring -G spring
RUN chown -R spring:spring /opt
USER spring

COPY --from=build /workspace/api-gateway/target/*.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", \
  "-javaagent:/opt/opentelemetry-javaagent.jar", \
  "-Djava.security.egd=file:/dev/./urandom", \
  "-XX:+UseContainerSupport", \
  "-XX:MaxRAMPercentage=75.0", \
  "-jar", "app.jar"]
