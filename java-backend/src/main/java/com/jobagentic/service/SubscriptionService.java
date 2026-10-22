package com.jobagentic.service;

import com.jobagentic.dto.SubscriptionResponse;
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

    @Value("${app.automation.daily-limit:20}")
    private int dailyLimit;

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
        Subscription subscription = getOrCreate(userId);
        subscription.setAutomationEnabled(enabled);
        return toResponse(entitlementOf(subscriptions.save(subscription)));
    }

    /** The engine's view, without creating a row or formatting dates. */
    @Transactional(readOnly = true)
    public Optional<Entitlement> entitlement(Long userId) {
        return subscriptions.findByUserId(userId).map(this::entitlementOf);
    }

    private Subscription getOrCreate(Long userId) {
        return subscriptions.findByUserId(userId).orElseGet(() -> subscriptions.save(Subscription.builder()
            .userId(userId)
            .plan(SubscriptionPlan.FREE.name())
            .status(SubscriptionStatus.ACTIVE.name())
            .automationEnabled(false)
            .build()));
    }

    private Entitlement entitlementOf(Subscription subscription) {
        SubscriptionPlan plan = SubscriptionPlan.parse(subscription.getPlan()).orElse(SubscriptionPlan.FREE);
        SubscriptionStatus status = statusOf(subscription.getStatus());
        LocalDateTime periodStart = periodStart(Timestamps.now());
        long used = usage.countByUserIdAndConsumedAtGreaterThanEqual(subscription.getUserId(), periodStart);
        long inFlight = tasks.countByUserIdAndStateIn(subscription.getUserId(),
            List.of(ApplicationTaskState.QUEUED.name(), ApplicationTaskState.CLAIMED.name()));
        long dailyUsed = tasks.countByUserIdAndCreatedAtGreaterThanEqualAndStateNot(
            subscription.getUserId(), LocalDate.now().atStartOfDay(), ApplicationTaskState.SKIPPED.name());
        long remaining = Math.max(0, plan.monthlyAllowance() - used - inFlight);

        return new Entitlement(
            subscription.getUserId(),
            plan,
            status,
            subscription.isAutomationEnabled(),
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
