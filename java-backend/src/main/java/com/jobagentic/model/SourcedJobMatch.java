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
 * One account's decision about one sourced posting.
 *
 * <p>A skipped posting is recorded on purpose. Without it, every match run
 * would score the same weak leads again and never reach the newer roles behind
 * them. The row also carries the score and the reason, so the feed can say why
 * a posting was passed over instead of silently hiding it.
 *
 * <p>{@code trackedJobId} points at the tracker row this decision produced. It
 * is nullable because the person may delete that role later; the decision is
 * still true history. The schema's foreign key clears the link rather than
 * deleting the decision.
 */
@Entity
@Table(name = "sourced_job_matches")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class SourcedJobMatch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "sourced_job_id", nullable = false)
    private Long sourcedJobId;

    /** SAVED when it entered the tracker, SKIPPED when it did not. */
    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "overall")
    private Integer overall;

    @Column(name = "reason", length = 500)
    private String reason;

    @Column(name = "tracked_job_id")
    private Long trackedJobId;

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
