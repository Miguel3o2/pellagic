# Pelagic, as one image: the site and the API are served from the same origin,
# so there is no CORS to configure and no pair of builds to keep in step.

# ---- 1. Build the site ----------------------------------------------------
FROM node:22-alpine AS web
WORKDIR /web
COPY package.json package-lock.json ./
RUN npm ci
COPY index.html tsconfig.json vite.config.ts ./
COPY src ./src
COPY public ./public
RUN npm run build

# ---- 2. Build the API, with the site bundled in ---------------------------
FROM maven:3.9-eclipse-temurin-17 AS api
WORKDIR /api
COPY java-backend/pom.xml ./
# Warm the dependency cache. A hiccup here costs time, not correctness.
RUN mvn -B -q -DskipTests dependency:go-offline || true
COPY java-backend/src ./src
# Spring Boot serves classpath:/static, so the built site becomes part of the jar.
COPY --from=web /web/dist ./src/main/resources/static
RUN mvn -B -q clean package -DskipTests

# ---- 3. Run ---------------------------------------------------------------
FROM eclipse-temurin:17-jre-alpine
RUN addgroup -S pelagic && adduser -S pelagic -G pelagic
WORKDIR /app
COPY --from=api /api/target/job-agentic-backend-*.jar app.jar
USER pelagic
EXPOSE 8080

# This image exists to be deployed, so it starts in production mode: the
# ProductionGuard checks then refuse to run on a public JWT secret, a
# console-only mail setup, or the embedded database. Read the README's
# "Before you ship" section before overriding that.
ENV SPRING_PROFILES_ACTIVE=prod
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75"

HEALTHCHECK --interval=30s --timeout=3s --start-period=45s --retries=3 \
  CMD wget -q -O /dev/null http://127.0.0.1:8080/api/health || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
