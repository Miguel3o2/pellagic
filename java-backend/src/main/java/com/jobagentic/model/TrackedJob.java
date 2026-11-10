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

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * A role the user is pursuing, and the evaluation of it once one has been run.
 *
 * <p>{@code jobTitle}, {@code company} and the pipeline {@code status} are the
 * identity of the row; the score fields and {@code reportJson} are filled in
 * when the role is scored, and refreshed if it is scored again. The report is
 * stored as JSON so a saved evaluation outlives the browser tab it was made in.
 *
 * <p>The owner is a plain {@code userId} rather than a mapped association: this
 * row is never traversed toward a {@link User}, so a mapping could only risk
 * pulling a password hash into a response by accident.
 */
@Entity
@Table(name = "tracked_jobs")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class TrackedJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "job_title", length = 255)
    private String jobTitle;

    @Column(name = "company", length = 255)
    private String company;

    @Column(name = "location", length = 255)
    private String location;

    @Column(name = "job_url", length = 1024)
    private String jobUrl;

    /** LIBRARY, PASTED, EVALUATION or SOURCED — where the row came from. */
    @Column(name = "source", length = 32)
    private String source;

    /** Kept so the role can be re-scored, or written about, without the posting. */
    @Column(name = "job_description", length = 100000)
    private String jobDescription;

    /**
     * True when the source labelled this role an easy apply. The flag is shown
     * to the customer and can be filtered on; it never makes the automation
     * engine submit on a third-party job board.
     */
    @Column(name = "easy_apply", nullable = false)
    private boolean easyApply;

    /** The date the source said the role was posted, when it supplied one. */
    @Column(name = "posted_at")
    private LocalDate postedAt;

    @Column(name = "resume_name", length = 255)
    private String resumeName;

    @Column(name = "overall")
    private Integer overall;

    @Column(name = "confidence")
    private Integer confidence;

    @Column(name = "verdict", length = 32)
    private String verdict;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    /**
     * When this role was most recently moved into APPLIED, or null if it never
     * was. Stamped on the transition into the status and re-stamped if the role
     * ever returns to it, so it always names the wait that is actually running.
     * Never cleared by moving on: the application was sent, and the date it was
     * sent is the one thing about it that cannot be reconstructed later.
     */
    @Column(name = "applied_at")
    private LocalDateTime appliedAt;

    /** The user's own notes. Never generated; only ever typed. */
    @Column(name = "notes", length = 4000)
    private String notes;

    /** The finished {@link EvaluationReport}, serialized, or null if unscored. */
    @Column(name = "report_json", length = 100000)
    private String reportJson;

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        LocalDateTime now = Timestamps.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
        if (status == null || status.isBlank()) {
            status = TrackedJobStatus.SAVED.name();
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Timestamps.now();
    }
}
