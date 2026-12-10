FROM node:22-alpine AS frontend
WORKDIR /frontend
COPY frontend/package.json frontend/package-lock.json* ./
RUN if [ -f package-lock.json ]; then npm ci --no-audit --no-fund; else npm install --no-audit --no-fund; fi
COPY frontend/ ./
RUN npm run build

FROM maven:3.10.0-eclipse-temurin-27 AS build
WORKDIR /app

COPY pom.xml .
# go-offline skips annotation processors (mapstruct-processor), so compiling a one-line stub here pulls them in too.
# This layer only changes with pom.xml: code changes then build without asking Maven Central for anything.
RUN \
    mvn -B -q dependency:go-offline \
    && mkdir -p src/main/java \
    && echo 'class DependencyWarmup {}' > src/main/java/DependencyWarmup.java \
    && mvn -B -q compile \
    && rm -rf src target

COPY src ./src
# The storefront is served by the API at "/" (Scalar stays at /scalar).
COPY --from=frontend /frontend/dist/ ./src/main/resources/static/
RUN \
    mvn -B -q package -DskipTests

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S app -G app
WORKDIR /app

COPY --from=build --chown=app:app /app/target/*.jar app.jar

USER app
EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=40s --retries=3 \
  CMD wget -qO- http://localhost:8080/health > /dev/null || exit 1

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-XX:+ExitOnOutOfMemoryError", "-jar", "app.jar"]
