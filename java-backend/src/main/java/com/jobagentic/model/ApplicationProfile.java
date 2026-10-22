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
 * The applicant's own answers to the questions application forms ask.
 *
 * <p>One row per account, created empty on first read. Empty is meaningful: the
 * extension treats an unanswered question as a reason to stop, never as a prompt
 * to infer. Name and email are not stored here — they come from the account, so
 * there is one place they can be changed.
 */
@Entity
@Table(name = "application_profiles")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class ApplicationProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "first_name", length = 120)
    private String firstName;

    @Column(name = "last_name", length = 120)
    private String lastName;

    @Column(name = "phone", length = 64)
    private String phone;

    /** City and country, in the customer's own words. */
    @Column(name = "location", length = 255)
    private String location;

    @Column(name = "linkedin_url", length = 500)
    private String linkedinUrl;

    @Column(name = "github_url", length = 500)
    private String githubUrl;

    @Column(name = "website_url", length = 500)
    private String websiteUrl;

    /** One of {@link YesNoPreference}, or null when unanswered. */
    @Column(name = "work_authorized", length = 32)
    private String workAuthorized;

    /** One of {@link YesNoPreference}, or null when unanswered. */
    @Column(name = "requires_sponsorship", length = 32)
    private String requiresSponsorship;

    /** Free text, because "USD 140,000" and "£85k" are both answers. */
    @Column(name = "salary_expectation", length = 120)
    private String salaryExpectation;

    @Column(name = "notice_period", length = 120)
    private String noticePeriod;

    @Column(name = "heard_about_us", length = 255)
    private String heardAboutUs;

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
