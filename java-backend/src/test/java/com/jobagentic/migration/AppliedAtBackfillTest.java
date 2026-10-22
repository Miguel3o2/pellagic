package com.jobagentic.migration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Timestamp;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * V11 is a data migration, so the schema tests cannot see it: a fresh database
 * runs the UPDATE before any APPLIED row exists. This test inserts the rows the
 * migration was written for and then runs the real SQL file again.
 *
 * <p>It covers the three cases the migration has to distinguish: a row with an
 * event log (the event date wins), a row older than the log (updated_at is the
 * best evidence left), and a row that is not APPLIED (nothing is stamped).
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class AppliedAtBackfillTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataSource dataSource;

    @Test
    void backfillsExistingAppliedRowsFromTheBestAvailableDate() throws Exception {
        LocalDateTime created = LocalDateTime.of(2026, 8, 1, 9, 0);
        LocalDateTime updated = LocalDateTime.of(2026, 8, 4, 17, 30);
        LocalDateTime appliedEvent = LocalDateTime.of(2026, 8, 5, 11, 15);
        LocalDateTime laterEvent = LocalDateTime.of(2026, 8, 9, 8, 0);

        long userId = insertUser("backfill-" + System.nanoTime() + "@example.com");

        long withHistory = insertJob(userId, "APPLIED", created, updated);
        insertEvent(withHistory, userId, "SAVED", "APPLIED", appliedEvent);
        insertEvent(withHistory, userId, "APPLIED", "INTERVIEWING", laterEvent);

        long withoutHistory = insertJob(userId, "APPLIED", created, updated);

        long stillSaved = insertJob(userId, "SAVED", created, updated);

        runMigration();

        assertEquals(appliedEvent, appliedAt(withHistory));
        assertEquals(updated, appliedAt(withoutHistory));
        assertNull(appliedAt(stillSaved));

        // Idempotent: a second run must not move a date that is already set.
        runMigration();
        assertEquals(appliedEvent, appliedAt(withHistory));
        assertEquals(updated, appliedAt(withoutHistory));
    }

    private long insertUser(String email) {
        jdbc.update(
            "insert into users (email, email_canonical, name, email_verified, token_version, created_at) "
                + "values (?, ?, ?, ?, ?, ?)",
            email, email, "Backfill Test", true, 0, Timestamp.valueOf(LocalDateTime.of(2026, 7, 1, 12, 0)));
        return jdbc.queryForObject("select id from users where email = ?", Long.class, email);
    }

    private long insertJob(long userId, String status, LocalDateTime createdAt, LocalDateTime updatedAt) {
        String title = "Backfill " + status + " " + System.nanoTime();
        jdbc.update(
            "insert into tracked_jobs (user_id, job_title, company, status, created_at, updated_at) "
                + "values (?, ?, ?, ?, ?, ?)",
            userId, title, "Backfill Co", status,
            Timestamp.valueOf(createdAt), Timestamp.valueOf(updatedAt));
        return jdbc.queryForObject("select id from tracked_jobs where job_title = ?", Long.class, title);
    }

    private void insertEvent(long jobId, long userId, String from, String to, LocalDateTime at) {
        jdbc.update(
            "insert into tracked_job_events (tracked_job_id, user_id, kind, from_status, to_status, created_at) "
                + "values (?, ?, ?, ?, ?, ?)",
            jobId, userId, "STATUS_CHANGED", from, to, Timestamp.valueOf(at));
    }

    private LocalDateTime appliedAt(long jobId) {
        return jdbc.queryForObject(
            "select applied_at from tracked_jobs where id = ?", LocalDateTime.class, jobId);
    }

    private void runMigration() throws Exception {
        ClassPathResource resource = new ClassPathResource("db/migration/V11__backfill_applied_at.sql");
        Connection connection = DataSourceUtils.getConnection(dataSource);
        try {
            ScriptUtils.executeSqlScript(connection, new EncodedResource(resource, StandardCharsets.UTF_8));
        } finally {
            DataSourceUtils.releaseConnection(connection, dataSource);
        }
    }
}
