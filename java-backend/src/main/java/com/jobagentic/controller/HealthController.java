package com.jobagentic.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Liveness and readiness.
 *
 * <p>{@code /api/health} answers whether the process is alive. It deliberately
 * does not touch the database: a transient database blip should not make the
 * host restart a healthy JVM. {@code /api/health/ready} is the check an uptime
 * monitor should watch; it returns 503 when the database cannot answer a
 * trivial query, so an outage is visible before a user finds it.
 */
@RestController
@RequestMapping("/api/health")
public class HealthController {

    private static final Logger logger = LoggerFactory.getLogger(HealthController.class);

    private final JdbcTemplate jdbcTemplate;

    public HealthController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> health() {
        return ResponseEntity.ok(body("ok", null));
    }

    @GetMapping("/ready")
    public ResponseEntity<Map<String, Object>> ready() {
        try {
            Integer answer = jdbcTemplate.queryForObject("select 1", Integer.class);
            if (answer != null && answer == 1) {
                return ResponseEntity.ok(body("ok", "up"));
            }
            logger.warn("Readiness check returned an unexpected database answer: {}", answer);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(body("degraded", "down"));
        } catch (DataAccessException e) {
            // The message is for the operator's log, not the response: a public
            // health endpoint must not leak connection strings or credentials.
            logger.warn("Readiness check failed: database is not reachable: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(body("degraded", "down"));
        }
    }

    private static Map<String, Object> body(String status, String database) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", status);
        body.put("timestamp", Instant.now().toString());
        if (database != null) {
            body.put("database", database);
        }
        return body;
    }
}
