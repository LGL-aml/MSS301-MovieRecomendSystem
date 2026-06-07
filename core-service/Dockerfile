# Build từ root context của monorepo
# docker build -f core-service/Dockerfile -t core-service .

FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace

COPY pom.xml ./
COPY api-gateway/pom.xml api-gateway/
COPY discovery-server/pom.xml discovery-server/
COPY iam-service/pom.xml iam-service/
COPY core-service/pom.xml core-service/

RUN apk add --no-cache maven && \
    mvn dependency:go-offline -pl core-service -am -q 2>/dev/null || true

COPY core-service/src core-service/src

RUN mvn package -pl core-service -am -DskipTests -q

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN addgroup -S spring && adduser -S spring -G spring
USER spring

COPY --from=build /workspace/core-service/target/*.jar app.jar

EXPOSE 8081

ENTRYPOINT ["java", \
  "-Djava.security.egd=file:/dev/./urandom", \
  "-XX:+UseContainerSupport", \
  "-XX:MaxRAMPercentage=75.0", \
  "-jar", "app.jar"]
