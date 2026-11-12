package com.jobagentic.service;

import com.jobagentic.dto.SubscriptionResponse;
import com.jobagentic.exception.ConflictException;
import com.jobagentic.model.ApplicationTaskState;
import com.jobagentic.model.Subscription;
import com.jobagentic.model.SubscriptionPlan;
import com.jobagentic.model.SubscriptionStatus;
import com.jobagentic.repository.ApplicationTaskRepository;
import com.jobagentic.repository.ApplicationUsageRepository;
import com.jobagentic.repository.SubscriptionRepository;
import com.jobagentic.util.Timestamps;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * The entitlement, and the one place quota arithmetic lives.
 *
 * <p>The month is a calendar month in the server's clock, counted from ledger
 * rows rather than a stored counter. A row is written only when an application
 * is reported sent, so a failure costs nothing, and deleting a role cannot
 * refund quota because the ledger deliberately outlives the role.
 *
 * <p>{@code inFlight} is subtracted from what is left: a prepared task is quota
 * the engine has already committed, and showing it as available would promise
 * the same application twice.
 */
@Service
public class SubscriptionService {

    private final SubscriptionRepository subscriptions;
    private final ApplicationUsageRepository usage;
    private final ApplicationTaskRepository tasks;

    @Value("${app.automation.daily-limit:22}")
    private int dailyLimit;

    @Value("${app.automation.allow-unattended:false}")
    private boolean unattendedAllowed;

    public SubscriptionService(SubscriptionRepository subscriptions,
                               ApplicationUsageRepository usage,
                               ApplicationTaskRepository tasks) {
        this.subscriptions = subscriptions;
        this.usage = usage;
        this.tasks = tasks;
    }

    /** The account's entitlement, creating a FREE row on first sight. */
    @Transactional
    public SubscriptionResponse get(Long userId) {
        return toResponse(entitlementOf(getOrCreate(userId)));
    }

    /**
     * Turns the standing instruction on or off. The plan is untouched: paying
     * and authorising are separate decisions, and pausing automation must not
     * look like cancelling a subscription.
     */
    @Transactional
    public SubscriptionResponse setAutomation(Long userId, boolean enabled) {
        return setAutomation(userId, enabled, null);
    }

    /**
     * Sets the standing instruction and, when supplied, the review gate.
     * Keeping the gate optional means an older client that only sends
     * {@code enabled} cannot accidentally turn review off.
     */
    @Transactional
    public SubscriptionResponse setAutomation(Long userId, boolean enabled, Boolean requireApproval) {
        Subscription subscription = getOrCreate(userId);
        subscription.setAutomationEnabled(enabled);
        if (requireApproval != null) {
            if (!requireApproval && !unattendedAllowed) {
                throw new ConflictException(
                    "Review is required during launch. Every prepared packet waits for you; "
                        + "unattended submission is not enabled on this server.");
            }
            subscription.setRequireApproval(requireApproval);
        }
        return toResponse(entitlementOf(subscriptions.save(subscription)));
    }

    /**
     * A completed Checkout Session. The plan comes from the session metadata,
     * which the server wrote before sending the customer to Stripe; a webhook
     * cannot choose an arbitrary plan for itself.
     */
    @Transactional
    public void applyStripeCheckout(Long userId, String customerId, String subscriptionId,
                                    SubscriptionPlan plan) {
        Subscription subscription = getOrCreate(userId);
        if (plan != null) {
            subscription.setPlan(plan.name());
        }
        subscription.setStatus(SubscriptionStatus.ACTIVE.name());
        subscription.setCancelAtPeriodEnd(false);
        subscription.setBillingPeriodEnd(null);
        if (customerId != null && !customerId.isBlank()) {
            subscription.setStripeCustomerId(customerId);
        }
        if (subscriptionId != null && !subscriptionId.isBlank()) {
            subscription.setStripeSubscriptionId(subscriptionId);
        }
        subscriptions.save(subscription);
    }

    /**
     * A Stripe subscription lifecycle event. Stripe is the source of truth for
     * status, but the plan is the one the checkout metadata recorded, so an
     * event cannot upgrade an account by editing its own metadata.
     */
    @Transactional
    public void applyStripeSubscription(Long userId, String customerId, String subscriptionId,
                                        SubscriptionPlan plan, SubscriptionStatus status,
                                        boolean cancelAtPeriodEnd, LocalDateTime billingPeriodEnd) {
        Subscription subscription = getOrCreate(userId);
        if (plan != null) {
            subscription.setPlan(plan.name());
        }
        if (status != null) {
            subscription.setStatus(status.name());
        }
        subscription.setCancelAtPeriodEnd(cancelAtPeriodEnd);
        subscription.setBillingPeriodEnd(billingPeriodEnd);
        if (customerId != null && !customerId.isBlank()) {
            subscription.setStripeCustomerId(customerId);
        }
        if (subscriptionId != null && !subscriptionId.isBlank()) {
            subscription.setStripeSubscriptionId(subscriptionId);
        }
        subscriptions.save(subscription);
    }

    /**
     * A cancelled subscription. The Stripe customer is kept so the portal still
     * works, but the entitlement returns to Free and the standing instruction is
     * turned off; the next checkout can use the same customer without creating a
     * second subscription.
     */
    @Transactional
    public void endStripeSubscription(Long userId, String customerId, String stripeSubscriptionId) {
        Subscription subscription = null;
        if (userId != null) {
            subscription = subscriptions.findByUserId(userId).orElse(null);
        }
        if (subscription == null && customerId != null && !customerId.isBlank()) {
            subscription = subscriptions.findByStripeCustomerId(customerId).orElse(null);
        }
        if (subscription == null) {
            return;
        }
        // An old subscription can be deleted after a replacement exists. Only the
        // subscription this account currently points at may end the entitlement.
        String current = subscription.getStripeSubscriptionId();
        if (stripeSubscriptionId != null && current != null && !stripeSubscriptionId.equals(current)) {
            return;
        }
        subscription.setPlan(SubscriptionPlan.FREE.name());
        subscription.setStatus(SubscriptionStatus.ACTIVE.name());
        subscription.setAutomationEnabled(false);
        subscription.setCancelAtPeriodEnd(false);
        subscription.setBillingPeriodEnd(null);
        subscription.setStripeSubscriptionId(null);
        subscriptions.save(subscription);
    }

    /**
     * Records a cancellation the customer made in-app. Stripe still owns the
     * renewal, but the page should be able to say "no next charge" immediately
     * instead of waiting for a webhook to make the customer's own action visible.
     */
    @Transactional
    public SubscriptionResponse markCancellationScheduled(Long userId, LocalDateTime billingPeriodEnd) {
        Subscription subscription = getOrCreate(userId);
        subscription.setCancelAtPeriodEnd(true);
        if (billingPeriodEnd != null) {
            subscription.setBillingPeriodEnd(billingPeriodEnd);
        }
        return toResponse(entitlementOf(subscriptions.save(subscription)));
    }

    /** Fallback for an event that names the Stripe customer but not the user. */
    @Transactional
    public void setStatusByStripeCustomer(String customerId, SubscriptionStatus status) {
        if (customerId == null || customerId.isBlank() || status == null) {
            return;
        }
        subscriptions.findByStripeCustomerId(customerId).ifPresent(subscription -> {
            subscription.setStatus(status.name());
            subscriptions.save(subscription);
        });
    }

    /** The engine's view, without creating a row or formatting dates. */
    @Transactional(readOnly = true)
    public Optional<Entitlement> entitlement(Long userId) {
        return subscriptions.findByUserId(userId).map(this::entitlementOf);
    }

    /** The Stripe customer, when the account has checked out at least once. */
    @Transactional(readOnly = true)
    public Optional<String> stripeCustomerId(Long userId) {
        return subscriptions.findByUserId(userId)
            .map(Subscription::getStripeCustomerId)
            .filter(value -> value != null && !value.isBlank());
    }

    /** The live Stripe subscription, if checkout has already created one. */
    @Transactional(readOnly = true)
    public Optional<String> stripeSubscriptionId(Long userId) {
        return subscriptions.findByUserId(userId)
            .map(Subscription::getStripeSubscriptionId)
            .filter(value -> value != null && !value.isBlank());
    }

    private Subscription getOrCreate(Long userId) {
        return subscriptions.findByUserId(userId).orElseGet(() -> subscriptions.save(Subscription.builder()
            .userId(userId)
            .plan(SubscriptionPlan.FREE.name())
            .status(SubscriptionStatus.ACTIVE.name())
            .automationEnabled(false)
            .requireApproval(true)
            .cancelAtPeriodEnd(false)
            .build()));
    }

    private Entitlement entitlementOf(Subscription subscription) {
        SubscriptionPlan plan = SubscriptionPlan.parse(subscription.getPlan()).orElse(SubscriptionPlan.FREE);
        SubscriptionStatus status = statusOf(subscription.getStatus());
        LocalDateTime periodStart = periodStart(Timestamps.now());
        long used = usage.countByUserIdAndConsumedAtGreaterThanEqual(subscription.getUserId(), periodStart);
        long inFlight = tasks.countByUserIdAndStateIn(subscription.getUserId(),
            List.of(ApplicationTaskState.PENDING_APPROVAL.name(),
                ApplicationTaskState.QUEUED.name(),
                ApplicationTaskState.CLAIMED.name()));
        long dailyUsed = tasks.countByUserIdAndCreatedAtGreaterThanEqualAndStateNot(
            subscription.getUserId(), LocalDate.now().atStartOfDay(), ApplicationTaskState.SKIPPED.name());
        long remaining = Math.max(0, plan.monthlyAllowance() - used - inFlight);

        return new Entitlement(
            subscription.getUserId(),
            plan,
            status,
            subscription.isAutomationEnabled(),
            subscription.isRequireApproval(),
            unattendedAllowed,
            subscription.isCancelAtPeriodEnd(),
            subscription.getBillingPeriodEnd(),
            subscription.getStripeCustomerId() != null && !subscription.getStripeCustomerId().isBlank(),
            used,
            inFlight,
            remaining,
            dailyUsed,
            dailyLimit,
            periodStart,
            periodStart.plusMonths(1));
    }

    private static SubscriptionResponse toResponse(Entitlement entitlement) {
        return SubscriptionResponse.builder()
            .plan(entitlement.plan().name())
            .status(entitlement.status().name())
            .automationEnabled(entitlement.automationEnabled())
            .approvalRequired(entitlement.approvalRequired())
            .unattendedAllowed(entitlement.unattendedAllowed())
            .cancelAtPeriodEnd(entitlement.cancelAtPeriodEnd())
            .billingPeriodEnd(entitlement.billingPeriodEnd() == null
                ? null
                : entitlement.billingPeriodEnd().toString())
            .billingManaged(entitlement.billingManaged())
            .monthlyAllowance(entitlement.plan().monthlyAllowance())
            .used(entitlement.used())
            .inFlight(entitlement.inFlight())
            .remaining(entitlement.remaining())
            .dailyLimit(entitlement.dailyLimit())
            .dailyUsed(entitlement.dailyUsed())
            .periodStart(entitlement.periodStart().toString())
            .periodEnd(entitlement.periodEnd().toString())
            .build();
    }

    private static SubscriptionStatus statusOf(String value) {
        try {
            return SubscriptionStatus.valueOf(value);
        } catch (IllegalArgumentException | NullPointerException e) {
            // An unrecognised status spends nothing. Failing closed matters more
            // than being helpful with a corrupt row.
            return SubscriptionStatus.PAUSED;
        }
    }

    private static LocalDateTime periodStart(LocalDateTime moment) {
        return moment.toLocalDate().withDayOfMonth(1).atStartOfDay();
    }

    /**
     * A snapshot the engine can budget from. {@code room} is the smaller of what
     * the month has left and what today's ceiling allows.
     */
    public record Entitlement(
        Long userId,
        SubscriptionPlan plan,
        SubscriptionStatus status,
        boolean automationEnabled,
        boolean approvalRequired,
        boolean unattendedAllowed,
        boolean cancelAtPeriodEnd,
        LocalDateTime billingPeriodEnd,
        boolean billingManaged,
        long used,
        long inFlight,
        long remaining,
        long dailyUsed,
        int dailyLimit,
        LocalDateTime periodStart,
        LocalDateTime periodEnd
    ) {

        public boolean canSpend() {
            return status == SubscriptionStatus.ACTIVE
                && automationEnabled
                && plan.monthlyAllowance() > 0
                && remaining > 0
                && dailyUsed < dailyLimit;
        }

        public int room() {
            return (int) Math.max(0, Math.min(remaining, dailyLimit - dailyUsed));
        }
    }
}
