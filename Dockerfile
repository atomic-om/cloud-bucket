FROM eclipse-temurin:21-jdk-alpine AS build

WORKDIR /workspace

COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle ./gradle
COPY src ./src

RUN sed -i 's/\r$//' gradlew && chmod +x gradlew \
    && ./gradlew bootJar --no-daemon -x test

FROM eclipse-temurin:21-jre-alpine AS runtime

WORKDIR /app

RUN addgroup -S cloudbucket && adduser -S -G cloudbucket cloudbucket \
    && mkdir -p /app/storage-data \
    && chown -R cloudbucket:cloudbucket /app

COPY --from=build /workspace/build/libs/*.jar app.jar
RUN chown cloudbucket:cloudbucket /app/app.jar

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
    CMD wget -q --spider http://localhost:8080/v3/api-docs || exit 1

USER cloudbucket

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
