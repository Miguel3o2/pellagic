package com.jobagentic.repository;

import com.jobagentic.model.StripeWebhookEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/** The webhook audit/idempotency log. */
@Repository
public interface StripeWebhookEventRepository extends JpaRepository<StripeWebhookEvent, Long> {

    boolean existsByEventId(String eventId);

    /**
     * The newest event already applied to a subscription. Only applied events
     * count: an unhandled type has no entitlement effect and must not make a
     * later lifecycle event look stale.
     */
    Optional<StripeWebhookEvent> findTopBySubscriptionIdAndOutcomeOrderByEventCreatedDescIdDesc(
        String subscriptionId, String outcome);
}
