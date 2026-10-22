# Pelagic — backend

Spring Boot 3.2 / Java 17 API for resume ↔ job-posting evaluation.

See the [root README](../README.md) for the full setup, environment variables,
deployment steps and how to enable social sign-in and email delivery.

## Run

```powershell
.\mvnw.cmd spring-boot:run        # macOS/Linux: ./mvnw spring-boot:run
```

## Test

```powershell
.\mvnw.cmd test
```

## Package

```powershell
.\mvnw.cmd clean package          # -> target/job-agentic-backend-1.0.0.jar
```

## Layout

```
src/main/java/com/jobagentic/
├── controller/    REST endpoints (evaluation, auth, runtime config)
├── service/       Evaluation, resume editing, auth, JWT, PDF/DOCX, users
├── config/        Security, JWT filter, OAuth2 success handler
├── model/ dto/    Domain models and request/response shapes
└── util/          Skill data and evaluation helpers
```

Configuration lives in `src/main/resources/application.properties` and reads
every environment-specific value (secrets, URLs, mail) from environment
variables.
