package com.jobagentic.model;

import com.jobagentic.util.Timestamps;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * One application the agent has been asked to send, and where it stands.
 *
 * <p>A task is the unit of work between the server and the customer's browser.
 * It names an {@link ApplicationRun} whose packet was frozen and authorised by
 * the standing instruction; the browser claims the task under a lease, submits
 * the real form, and reports the outcome. The lease is what stops a closed
 * laptop from holding a task forever.
 *
 * <p>Unique per (owner, role, channel): a role the agent has looked at once is
 * not asked about again, including when the answer was "skipped".
 */
@Entity
@Table(name = "application_tasks")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class ApplicationTask {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "tracked_job_id", nullable = false)
    private Long trackedJobId;

    /** Null when the task was skipped before a packet existed. */
    @Column(name = "run_id")
    private Long runId;

    @Column(name = "channel", nullable = false, length = 32)
    private String channel;

    /** One of {@link ApplicationTaskState}. */
    @Column(name = "state", nullable = false, length = 32)
    private String state;

    /** Claims so far. A task that keeps coming back is eventually blocked. */
    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "lease_until")
    private LocalDateTime leaseUntil;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        LocalDateTime now = Timestamps.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Timestamps.now();
    }
}
