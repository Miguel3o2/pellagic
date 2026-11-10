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
 * One attempt to compose an application with a model.
 *
 * <p>This is the cost ledger, separate from {@link ApplicationUsage}, which
 * counts applications against a plan. A composer attempt can spend tokens even
 * when its draft is refused, and it can be made before any application is sent.
 * Keeping the two ledgers apart means a failed draft cannot consume a
 * customer's allowance, and a submission cannot hide a model bill.
 *
 * <p>{@code tokenCount} is null when the provider failed before a response could
 * be measured. That is an honest "unknown", not a zero: the row still records
 * the attempt, and the summary counts it separately.
 */
@Entity
@Table(name = "ai_composition_usage")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class AiCompositionUsage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** Null when the run was deleted; the cost is still the account's. */
    @Column(name = "run_id")
    private Long runId;

    /** COMPOSED or FALLBACK. DETERMINISTIC attempts spend nothing and are not stored. */
    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "model")
    private String model;

    @Column(name = "prompt_version")
    private String promptVersion;

    @Column(name = "composer_version")
    private String composerVersion;

    @Column(name = "token_count")
    private Integer tokenCount;

    /** Estimated provider cost in millionths of a dollar, at the rate in force at write time. */
    @Column(name = "cost_micros")
    private Long costMicros;

    /** The flags or validation violations that explain a fallback. */
    @Column(name = "reason")
    private String reason;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Timestamps.now();
        }
    }
}
