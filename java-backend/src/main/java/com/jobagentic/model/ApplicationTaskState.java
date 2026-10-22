package com.jobagentic.model;

/**
 * Where an automation task stands.
 *
 * <pre>
 *   QUEUED ──claim──▶ CLAIMED ──submitted──▶ SUBMITTED
 *     ▲                  │
 *     └──lease expires───┘        failed ──▶ FAILED
 *                                 blocked ─▶ BLOCKED
 *   (prepare refused) ────────────────────▶ SKIPPED
 * </pre>
 *
 * <p>QUEUED means a packet is prepared and authorised, waiting for a browser.
 * CLAIMED means a browser has taken it under a lease. SUBMITTED is the only
 * state that consumes quota. SKIPPED carries a reason for a role the agent
 * looked at and declined; it exists so the next sweep does not ask again.
 */
public enum ApplicationTaskState {
    QUEUED,
    CLAIMED,
    SUBMITTED,
    FAILED,
    BLOCKED,
    SKIPPED
}
