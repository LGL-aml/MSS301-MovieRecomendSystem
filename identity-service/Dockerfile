# Build từ root context của monorepo
# docker build -f identity-service/Dockerfile -t identity-service .

FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace

COPY pom.xml ./
COPY api-gateway/pom.xml api-gateway/
COPY discovery-server/pom.xml discovery-server/
COPY identity-service/pom.xml identity-service/
COPY core-service/pom.xml core-service/

RUN apk add --no-cache maven && \
    mvn dependency:go-offline -pl identity-service -am -q 2>/dev/null || true

COPY identity-service/src identity-service/src

RUN mvn package -pl identity-service -am -DskipTests -q

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN addgroup -S spring && adduser -S spring -G spring
USER spring

COPY --from=build /workspace/identity-service/target/*.jar app.jar

EXPOSE 8082

ENTRYPOINT ["java", \
  "-Djava.security.egd=file:/dev/./urandom", \
  "-XX:+UseContainerSupport", \
  "-XX:MaxRAMPercentage=75.0", \
  "-jar", "app.jar"]
