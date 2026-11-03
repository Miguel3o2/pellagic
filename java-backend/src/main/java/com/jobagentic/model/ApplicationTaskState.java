package com.jobagentic.model;

/**
 * Where an automation task stands.
 *
 * <pre>
 *   PENDING_APPROVAL ──approve──▶ QUEUED ──claim──▶ CLAIMED ──submitted──▶ SUBMITTED
 *                                    ▲                  │
 *                                    └──lease expires───┘        failed ──▶ FAILED
 *                                                                 blocked ─▶ BLOCKED
 *   (prepare refused) ─────────────────────────────────────────▶ SKIPPED
 * </pre>
 *
 * <p>PENDING_APPROVAL means the packet is frozen and paid for but a person has
 * asked to read it before the browser may send it. QUEUED means it is authorised
 * and waiting for a browser. CLAIMED means a browser has taken it under a lease.
 * SUBMITTED is the only state that consumes quota. SKIPPED carries a reason for
 * a role the agent looked at and declined; it exists so the next sweep does not
 * ask again.
 */
public enum ApplicationTaskState {
    PENDING_APPROVAL,
    QUEUED,
    CLAIMED,
    SUBMITTED,
    FAILED,
    BLOCKED,
    SKIPPED
}
