package com.jobagentic.repository;

import com.jobagentic.model.Subscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Entitlements. One row per account, reachable only through the account. */
@Repository
public interface SubscriptionRepository extends JpaRepository<Subscription, Long> {

    Optional<Subscription> findByUserId(Long userId);

    Optional<Subscription> findByStripeCustomerId(String stripeCustomerId);

    Optional<Subscription> findByStripeSubscriptionId(String stripeSubscriptionId);

    /**
     * The sweep's working set: plans that are paid up and have been told to act.
     * A plan with automation off is not in this list, which is the whole point of
     * keeping the two flags apart.
     */
    List<Subscription> findByStatusAndAutomationEnabledTrue(String status);
}
