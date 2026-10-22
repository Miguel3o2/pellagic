package com.jobagentic.model;

/**
 * Where an application run stands.
 *
 * <pre>
 *   PREPARED ──confirm──▶ CONFIRMED ──submitted──▶ SUBMITTED
 *      │                     │
 *      │                     └────failed──────────▶ FAILED
 *      └────────cancel───────┴────cancel──────────▶ CANCELLED
 * </pre>
 *
 * <p>PREPARED means a packet exists and nobody has approved it. CONFIRMED means
 * the customer has approved that exact packet; it is the only state from which a
 * submission can be reported. SUBMITTED, FAILED and CANCELLED are terminal: a
 * retry is a new attempt, with its own row and its own audit trail.
 */
public enum ApplicationState {
    PREPARED,
    CONFIRMED,
    SUBMITTED,
    FAILED,
    CANCELLED
}
