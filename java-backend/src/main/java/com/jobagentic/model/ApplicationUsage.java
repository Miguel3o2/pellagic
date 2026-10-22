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
 * One application counted against an allowance.
 *
 * <p>A ledger row, not a counter. The row is written in the same transaction as
 * the run's SUBMITTED transition, and only for an application that was actually
 * reported sent, so a failed attempt never costs the customer quota. Counting
 * rows inside a period is how "used this month" is answered; there is no counter
 * that can drift from the record.
 *
 * <p>No foreign key to the task or the run: deleting a tracked role must not
 * refund quota for an application that really went out. The account cascade is
 * the only thing that removes these rows.
 */
@Entity
@Table(name = "application_usage")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class ApplicationUsage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "task_id", nullable = false)
    private Long taskId;

    @Column(name = "run_id")
    private Long runId;

    @Column(name = "consumed_at", nullable = false)
    private LocalDateTime consumedAt;

    @PrePersist
    void onCreate() {
        if (consumedAt == null) {
            consumedAt = Timestamps.now();
        }
    }
}
