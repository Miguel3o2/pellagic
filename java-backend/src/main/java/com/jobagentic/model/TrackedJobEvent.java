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
 * One thing that happened to a tracked role, and when.
 *
 * <p>The parent row holds the current state; this holds how it got there. The
 * distinction matters because the parent's {@code updatedAt} moves for reasons
 * that have nothing to do with the pipeline — a note being edited, the role
 * being scored again — so it can never answer "how long has this been sitting in
 * APPLIED".
 *
 * <p>Written only by {@link com.jobagentic.service.TrackedJobService}, in the
 * same transaction as the change it describes. A history that can disagree with
 * the row it describes is worse than no history.
 *
 * <p>Parents are referenced by plain id rather than a mapped association, for
 * the same reason {@link TrackedJob} keeps {@code userId} as a plain id: reading
 * a timeline can then never pull a parent row's contents into a response.
 */
@Entity
@Table(name = "tracked_job_events")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class TrackedJobEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @Column(name = "tracked_job_id", nullable = false)
    private Long trackedJobId;

    /** The owner, carried here so a timeline never has to join to find it. */
    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** One of {@link TrackedJobEventKind}. */
    @Column(name = "kind", nullable = false, length = 32)
    private String kind;

    @Column(name = "from_status", length = 32)
    private String fromStatus;

    @Column(name = "to_status", length = 32)
    private String toStatus;

    @Column(name = "note", length = 500)
    private String note;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Timestamps.now();
        }
    }
}
