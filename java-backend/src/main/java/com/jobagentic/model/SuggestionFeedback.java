package com.jobagentic.model;

/**
 * One de-identified feedback row for an AI suggestion.
 *
 * <p>It records what the person did with a {@code VERIFIED} or {@code SUGGESTED}
 * term and the evidence the suggestion carried at the time. It deliberately has
 * no score-lift role: the effectiveness gate reads only
 * {@link KeywordObservation} rows, and this stream is never part of that
 * calculation.
 *
 * <p>The account link is the same one-way subject hash used by the rest of the
 * consented corpus, so an account deletion can remove these files exactly.
 */
public record SuggestionFeedback(
    String feedbackId,
    String submittedAt,
    String consentSubjectHash,
    String consentVersion,
    String action,
    String keyword,
    String tier,
    int sampleSize,
    Double observedLift,
    int matchedSamples,
    int missingSamples,
    String jobTitle,
    String jobCompany,
    String jobDomain,
    String jobSeniority
) {
}
