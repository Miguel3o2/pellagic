package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * The entitlement as the account sees it.
 *
 * <p>{@code remaining} subtracts both what has been sent and what is already
 * prepared and waiting for a browser. Those tasks are going to be counted the
 * moment they are reported, so showing them as available would promise quota
 * the engine has already committed.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SubscriptionResponse {

    /** FREE, STARTER or PRO. */
    private String plan;

    /** ACTIVE or PAUSED. */
    private String status;

    /** The standing instruction. Off until the customer turns it on. */
    private boolean automationEnabled;

    /**
     * When true, prepared packets wait in PENDING_APPROVAL until a person
     * releases them. The agent may prepare, but the browser may not send
     * unattended work.
     */
    private boolean approvalRequired;

    /**
     * True when this deployment permits the review gate to be turned off. The
     * launch stance is false: review is a product guarantee, not a preference
     * hidden in a settings panel.
     */
    private boolean unattendedAllowed;

    /** True when Stripe will not renew and the paid period is running out. */
    private boolean cancelAtPeriodEnd;

    /** The last moment of the paid billing period, ISO-8601, when known. */
    private String billingPeriodEnd;

    /** True when a Stripe customer exists, so the portal can be opened. */
    private boolean billingManaged;

    private int monthlyAllowance;

    /** Applications reported sent in this calendar month. */
    private long used;

    /** Prepared and waiting for a browser, not yet counted. */
    private long inFlight;

    private long remaining;

    /** The per-day ceiling that spreads the allowance out. */
    private int dailyLimit;

    /** Tasks created today, excluding roles that were skipped. */
    private long dailyUsed;

    /** First moment of the current quota month, ISO-8601. */
    private String periodStart;

    /** First moment of the next quota month, exclusive. */
    private String periodEnd;
}
