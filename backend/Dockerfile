# ==============================================================================
# STAR PLATFORM — Production Multi-Stage Dockerfile (Java 21 LTS, Non-Root User)
# ==============================================================================
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw dependency:go-offline -B
COPY src src
RUN ./mvnw package -DskipTests -B

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

# Create non-root user for container security
RUN addgroup -S starplatform && adduser -S starplatform -G starplatform
COPY --from=build /workspace/target/star-platform-backend-*.jar app.jar
RUN mkdir -p /app/storage/uploads && chown -R starplatform:starplatform /app

USER starplatform
EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=25s --retries=3 \
  CMD wget -qO- http://localhost:8080/actuator/health || exit 1

ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
