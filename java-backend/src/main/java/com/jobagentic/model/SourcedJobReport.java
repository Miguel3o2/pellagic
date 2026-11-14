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
 * One account saying a posting looks closed.
 *
 * <p>The report is account-scoped on purpose. One person following a stale link
 * is not evidence that a role is gone for everyone, and the provider's own
 * listing stays the authority: a posting that leaves its board is deactivated by
 * the refresh, not by a report. The report hides the posting from the reporter's
 * feed and scoring so a dead link stops wasting their time.
 *
 * <p>The unique key on (sourced_job_id, user_id) makes reporting idempotent, and
 * undoing a report is a delete.
 */
@Entity
@Table(name = "sourced_job_reports")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class SourcedJobReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @Column(name = "sourced_job_id", nullable = false)
    private Long sourcedJobId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** EXPIRED is the only reason today; the column leaves room for more. */
    @Column(name = "reason", nullable = false, length = 32)
    private String reason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Timestamps.now();
        }
    }
}
