package com.jobagentic.model;

/**
 * Whether a subscription is allowed to spend its allowance.
 *
 * <p>ACTIVE is the only state the engine acts on. PAUSED exists so a failed
 * payment, a cancellation or a customer's own "stop for now" can halt spending
 * without deleting the plan or the history.
 */
public enum SubscriptionStatus {
    ACTIVE,
    PAUSED
}
