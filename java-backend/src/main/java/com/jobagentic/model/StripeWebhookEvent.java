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
 * One Stripe webhook event this deployment has seen.
 *
 * <p>The unique {@code eventId} is the idempotency key: Stripe retries a
 * delivery until it receives a 2xx, and a retry must not apply the same
 * entitlement change twice. {@code eventCreated} is Stripe's clock, used to
 * ignore an older event that arrives after a newer one for the same
 * subscription. {@code outcome} records what the service did, so an operator
 * can tell an applied event from a stale or unhandled one without replaying it.
 */
@Entity
@Table(name = "stripe_webhook_events")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class StripeWebhookEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @Column(name = "event_id", nullable = false, length = 255)
    private String eventId;

    @Column(name = "event_type", nullable = false, length = 255)
    private String eventType;

    /** Stripe's {@code created} field, in epoch seconds. */
    @Column(name = "event_created", nullable = false)
    private long eventCreated;

    @Column(name = "subscription_id", length = 255)
    private String subscriptionId;

    @Column(name = "user_id")
    private Long userId;

    /** APPLIED, STALE, IGNORED, UNREADABLE or UNHANDLED. */
    @Column(name = "outcome", nullable = false, length = 32)
    private String outcome;

    @Column(name = "processed_at", nullable = false)
    private LocalDateTime processedAt;

    @PrePersist
    void onCreate() {
        if (processedAt == null) {
            processedAt = Timestamps.now();
        }
    }
}
