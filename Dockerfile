# check=skip=SecretsUsedInArgOrEnv
# Pelagic, as one image: the site and the API are served from the same origin,
# so there is no CORS to configure and no pair of builds to keep in step.
#
# The PostHog project key is public by design: Vite compiles it into the browser
# bundle. BuildKit's secret heuristic flags the ARG/ENV name, so that one check
# is skipped above. Never pass a real server secret as a build arg.

# ---- 1. Build the site ----------------------------------------------------
FROM node:22-alpine AS web
WORKDIR /web
COPY package.json package-lock.json ./
RUN npm ci
COPY index.html tsconfig.json vite.config.ts ./
COPY src ./src
COPY public ./public
# Vite inlines VITE_* values at build time; setting them only on the running
# container has no effect. Pass the public ones as build args:
#   docker build --build-arg VITE_POSTHOG_KEY=... -t pelagic .
ARG VITE_API_URL=
ARG VITE_POSTHOG_KEY=
ARG VITE_POSTHOG_HOST=https://us.i.posthog.com
ENV VITE_API_URL=$VITE_API_URL \
    VITE_POSTHOG_KEY=$VITE_POSTHOG_KEY \
    VITE_POSTHOG_HOST=$VITE_POSTHOG_HOST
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
# The corpus directory is created here so a named volume mounted over it keeps
# the non-root user's ownership. Without this, enabling the corpus on a fresh
# volume fails to write.
RUN addgroup -S pelagic && adduser -S pelagic -G pelagic \
    && mkdir -p /var/lib/pelagic/training \
    && chown -R pelagic:pelagic /var/lib/pelagic
WORKDIR /app
COPY --from=api /api/target/job-agentic-backend-*.jar app.jar
# The embedded database is refused in production, but the guard runs after
# Flyway. A writable data directory lets the guard report the real problem
# instead of an H2 permission error on a container with no datasource.
RUN mkdir -p /app/data && chown pelagic:pelagic /app/data
# Keep the optional corpus on the writable volume even when the operator forgets
# to set TRAINING_CORPUS_DIR. An explicit value still wins.
ENV TRAINING_CORPUS_DIR=/var/lib/pelagic/training
USER pelagic
EXPOSE 8080

# This image exists to be deployed, so it starts in production mode: the
# ProductionGuard checks then refuse to run on a public JWT secret, a
# console-only mail setup, or the embedded database. Read the README's
# "Before you ship" section before overriding that.
ENV SPRING_PROFILES_ACTIVE=prod
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75"

HEALTHCHECK --interval=30s --timeout=3s --start-period=45s --retries=3 \
  CMD wget -q -O /dev/null "http://127.0.0.1:${PORT:-8080}/api/health" || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
