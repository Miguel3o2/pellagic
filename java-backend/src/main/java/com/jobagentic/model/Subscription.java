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
 * What an account is entitled to, and whether it has agreed to unattended
 * applications.
 *
 * <p>Two separate facts, deliberately not one. The plan says how many
 * applications a month are bought; {@code automationEnabled} says the customer
 * has given a standing instruction to let the agent prepare and authorise them.
 * A paid plan with automation off spends nothing, and the engine never treats
 * payment as consent.
 */
@Entity
@Table(name = "subscriptions")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class Subscription {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** One of {@link SubscriptionPlan}. */
    @Column(name = "plan", nullable = false, length = 32)
    private String plan;

    /** One of {@link SubscriptionStatus}. */
    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "automation_enabled", nullable = false)
    private boolean automationEnabled;

    /**
     * When true, the sweep freezes a packet but leaves it in PENDING_APPROVAL.
     * A person releases it from the dashboard before the browser may claim it.
     * This is separate from {@code automationEnabled}: the agent may prepare
     * work without being allowed to send it unattended.
     */
    @Column(name = "require_approval", nullable = false)
    private boolean requireApproval;

    /**
     * True when the customer has cancelled and the paid period is running out.
     * Stripe will not renew; the allowance remains usable until
     * {@code billingPeriodEnd}. This is deliberately separate from the plan so
     * "cancelled" never looks like "already lost access".
     */
    @Column(name = "cancel_at_period_end", nullable = false)
    private boolean cancelAtPeriodEnd;

    /** The last moment of the paid billing period, when Stripe has told us. */
    @Column(name = "billing_period_end")
    private LocalDateTime billingPeriodEnd;

    /** Set by Stripe Checkout; null until the account has a billing customer. */
    @Column(name = "stripe_customer_id", length = 255)
    private String stripeCustomerId;

    /** The active Stripe subscription, if any. Kept for portal/webhook lookup. */
    @Column(name = "stripe_subscription_id", length = 255)
    private String stripeSubscriptionId;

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
