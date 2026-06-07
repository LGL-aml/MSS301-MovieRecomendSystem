# Build từ root context của monorepo
# docker build -f iam-service/Dockerfile -t iam-service .

FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace

COPY pom.xml ./
COPY api-gateway/pom.xml api-gateway/
COPY discovery-server/pom.xml discovery-server/
COPY iam-service/pom.xml iam-service/
COPY core-service/pom.xml core-service/

RUN apk add --no-cache maven && \
    mvn dependency:go-offline -pl iam-service -am -q 2>/dev/null || true

COPY iam-service/src iam-service/src

RUN mvn package -pl iam-service -am -DskipTests -q

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN addgroup -S spring && adduser -S spring -G spring
USER spring

COPY --from=build /workspace/iam-service/target/*.jar app.jar

EXPOSE 8082

ENTRYPOINT ["java", \
  "-Djava.security.egd=file:/dev/./urandom", \
  "-XX:+UseContainerSupport", \
  "-XX:MaxRAMPercentage=75.0", \
  "-jar", "app.jar"]
