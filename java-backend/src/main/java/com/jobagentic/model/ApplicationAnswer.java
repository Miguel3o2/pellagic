package com.jobagentic.model;

import java.util.List;

/**
 * One question on an application form and the answer that will be given for it.
 *
 * <p>The packet stores more than the text because the review screen has to show
 * where the answer came from and whether a person confirmed it. A sensitive or
 * legal answer is never treated as approved merely because a model wrote it:
 * {@code explicitlyConfirmed} changes only after a user action.
 */
public record ApplicationAnswer(
    String question,
    String answer,
    String source,
    List<String> evidence,
    double confidence,
    String questionKind,
    boolean explicitlyConfirmed,
    List<String> flags,
    boolean requiresUserReview
) {

    public ApplicationAnswer {
        evidence = evidence == null ? List.of() : evidence.stream().filter(item -> item != null).toList();
        flags = flags == null ? List.of() : flags.stream().filter(item -> item != null).toList();
    }

    /**
     * A legacy two-field answer. Answers written before the composer existed were
     * the customer's own, so they count as already confirmed.
     */
    public ApplicationAnswer(String question, String answer) {
        this(question, answer, "USER", List.of(), 1.0, "UNKNOWN", true, List.of(), false);
    }

    public ApplicationAnswer withConfirmation(boolean confirmed) {
        return new ApplicationAnswer(
            question, answer, source, evidence, confidence, questionKind,
            confirmed, flags, requiresUserReview);
    }
}
