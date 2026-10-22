package com.jobagentic.model;

import com.jobagentic.util.Timestamps;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * One attempt at one application.
 *
 * <p>The row moves through {@link ApplicationState}; the packet it carries never
 * changes after it is written. {@code attempt} is the retry ordinal for a role
 * and channel, and {@code idempotencyKey} is unique, so two preparations of the
 * same attempt cannot both exist.
 *
 * <p>The owner is a plain id and the role is a plain id, matching the rest of the
 * schema: a run can be read without pulling a user or a posting into memory, and
 * the database cascades the row away with the account.
 */
@Entity
@Table(name = "application_runs")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class ApplicationRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "tracked_job_id", nullable = false)
    private Long trackedJobId;

    @Column(name = "resume_id")
    private Long resumeId;

    /** One of {@link ApplicationChannel}. */
    @Column(name = "channel", nullable = false, length = 32)
    private String channel;

    /** One of {@link ApplicationState}. */
    @Column(name = "state", nullable = false, length = 32)
    private String state;

    /** Zero for the first try, then one per failed or cancelled attempt. */
    @Column(name = "attempt", nullable = false)
    private int attempt;

    @Column(name = "idempotency_key", nullable = false, length = 160)
    private String idempotencyKey;

    /** SHA-256 of {@code packetJson}, hex. What the customer approves. */
    @Column(name = "packet_hash", nullable = false, length = 64)
    private String packetHash;

    @Column(name = "packet_json", nullable = false, length = 200000)
    private String packetJson;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "confirmed_at")
    private LocalDateTime confirmedAt;

    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Timestamps.now();
        }
    }
}
