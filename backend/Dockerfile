# Build stage: compiles and packages the app (tests run separately with `mvn verify`).
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package

# Runtime stage: a small JRE image, running as a non-root user.
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S duck && adduser -S duck -G duck
WORKDIR /app
COPY --from=build /src/target/duck-store-1.0.0.jar app.jar
USER duck
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=30s --retries=5 \
  CMD wget -qO- http://localhost:8080/actuator/health/readiness | grep -q UP || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
