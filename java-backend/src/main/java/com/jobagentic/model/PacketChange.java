package com.jobagentic.model;

/**
 * One auditable resume edit frozen into an application packet.
 *
 * <p>This is the packet-facing twin of the composer's internal change record.
 * The model package owns it so a stored packet does not depend on a service
 * package. {@code evidence} names the resume line or profile field that supports
 * the edit; an edit without evidence is rejected before it reaches a packet.
 */
public record PacketChange(
    String kind,
    String before,
    String after,
    String evidence,
    double confidence,
    boolean requiresUserAcceptance
) {
}
