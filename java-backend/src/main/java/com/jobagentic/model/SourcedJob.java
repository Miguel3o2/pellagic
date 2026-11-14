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
 * A public posting pulled from an employer's applicant tracking system.
 *
 * <p>This row is shared by every account: the posting is public, and the feed
 * would otherwise duplicate the same description once per user. Nothing here
 * names a person. The account-specific decision lives in
 * {@link SourcedJobMatch}.
 *
 * <p>{@code provider} + {@code externalId} is the identity. It is what makes a
 * refresh an update instead of a second copy, and what lets a posting be found
 * again after it has left the board. {@code active} is the feed's filter, not a
 * deletion: a closed posting is still useful history for a tracker row that
 * came from it.
 */
@Entity
@Table(name = "sourced_jobs")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class SourcedJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /** greenhouse, lever or ashby. */
    @Column(name = "provider", nullable = false, length = 32)
    private String provider;

    /** The provider's own id for the posting. */
    @Column(name = "external_id", nullable = false, length = 255)
    private String externalId;

    /** The board token the posting was found on, e.g. "stripe". */
    @Column(name = "board", nullable = false, length = 255)
    private String board;

    @Column(name = "company", nullable = false, length = 255)
    private String company;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Column(name = "location", length = 255)
    private String location;

    @Column(name = "job_url", nullable = false, length = 1024)
    private String jobUrl;

    /**
     * The URL reduced to a conservative identity: lowercased, without the
     * fragment, query string, scheme, leading "www." or trailing slash.
     *
     * <p>It exists only to recognise the same posting arriving from a second
     * provider. It is never shown; {@code jobUrl} is what the person opens. A
     * company-and-title match would be wrong, because two openings with the
     * same title at the same employer are often different roles in different
     * places.
     */
    @Column(name = "canonical_url", length = 1024)
    private String canonicalUrl;

    /** Plain text, HTML stripped before it is stored. */
    @Column(name = "description", length = 60000)
    private String description;

    @Column(name = "department", length = 255)
    private String department;

    @Column(name = "employment_type", length = 64)
    private String employmentType;

    /**
     * The provider's own salary sentence, kept verbatim for display. A posting
     * that says "Competitive" keeps that word rather than a made-up number.
     */
    @Column(name = "salary_text", length = 255)
    private String salaryText;

    /** Amounts in the currency and period the provider stated. */
    @Column(name = "salary_min", precision = 12, scale = 2)
    private BigDecimal salaryMin;

    @Column(name = "salary_max", precision = 12, scale = 2)
    private BigDecimal salaryMax;

    @Column(name = "salary_currency", length = 3)
    private String salaryCurrency;

    /** YEAR, MONTH, WEEK, DAY or HOUR; null when the board did not say. */
    @Column(name = "salary_period", length = 16)
    private String salaryPeriod;

    /**
     * The stated range converted to a year for comparison only. It is null when
     * the period is unknown, and it is never a currency conversion: a GBP row
     * is only compared with a GBP filter.
     */
    @Column(name = "salary_annual_min", precision = 14, scale = 2)
    private BigDecimal salaryAnnualMin;

    @Column(name = "salary_annual_max", precision = 14, scale = 2)
    private BigDecimal salaryAnnualMax;

    /** Null when the board does not say; false is a real "on-site" answer. */
    @Column(name = "remote")
    private Boolean remote;

    /** When the employer published it, or null when the board does not say. */
    @Column(name = "posted_at")
    private LocalDateTime postedAt;

    @Column(name = "first_seen_at", nullable = false, updatable = false)
    private LocalDateTime firstSeenAt;

    @Column(name = "last_seen_at", nullable = false)
    private LocalDateTime lastSeenAt;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        LocalDateTime now = Timestamps.now();
        if (firstSeenAt == null) {
            firstSeenAt = now;
        }
        if (lastSeenAt == null) {
            lastSeenAt = now;
        }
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
