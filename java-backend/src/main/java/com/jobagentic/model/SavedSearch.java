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

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One person's saved view of the public feed.
 *
 * <p>The filters are the same values the feed accepts, so applying a saved
 * search and searching by hand cannot drift apart. A null filter means "not
 * narrowed", which is why the columns are nullable rather than defaulted: an
 * empty string would be a filter for the empty string.
 *
 * <p>The owner is a plain {@code userId}, following the tracker's rule. This
 * row never needs to be traversed toward a {@link User}, and a mapping would
 * only create a way to pull a password hash into a response by accident.
 */
@Entity
@Table(name = "saved_searches")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class SavedSearch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "name", nullable = false, length = 80)
    private String name;

    /** The words the person typed, without the feed's LIKE wildcards. */
    @Column(name = "query", length = 200)
    private String query;

    @Column(name = "provider", length = 32)
    private String provider;

    @Column(name = "location", length = 120)
    private String location;

    /** REMOTE, HYBRID or ONSITE; null means any. */
    @Column(name = "work_mode", length = 16)
    private String workMode;

    @Column(name = "posted_within_days")
    private Integer postedWithinDays;

    @Column(name = "salary_only", nullable = false)
    private boolean salaryOnly;

    @Column(name = "min_salary", precision = 12, scale = 2)
    private BigDecimal minSalary;

    @Column(name = "salary_currency", length = 3)
    private String salaryCurrency;

    /** False stops the email; the view itself is kept. */
    @Column(name = "digest_enabled", nullable = false)
    private boolean digestEnabled;

    /** The capability in the unsubscribe link. Random, unique, no account id. */
    @Column(name = "digest_token", nullable = false, length = 64)
    private String digestToken;

    /** When this search was last included in a delivered email. */
    @Column(name = "last_digest_at")
    private LocalDateTime lastDigestAt;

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
