package com.jobagentic.service.application;

/**
 * One proposed resume edit, with the evidence that is supposed to support it.
 *
 * <p>{@code before} and {@code after} are the visible diff. {@code evidence} is
 * a line from the original resume or a profile fact. A change that cannot name
 * its evidence is rejected.
 */
public record ResumeChange(
    ResumeChangeKind kind,
    String before,
    String after,
    String evidence,
    double confidence,
    boolean requiresUserAcceptance
) {
}
