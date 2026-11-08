package com.jobagentic.service.application;

/**
 * The classifier's answer for one form label.
 *
 * <p>{@code requiresExplicitConfirmation} is true for sensitive and legal
 * questions. {@code requiresUserInput} is true when the draft cannot be
 * completed without the person, including an unknown required question.
 * {@code promptInjectionSuspected} never changes the classification by itself;
 * it is an audit flag for the review screen.
 */
public record QuestionClassification(
    QuestionKind kind,
    boolean requiresExplicitConfirmation,
    boolean requiresUserInput,
    boolean promptInjectionSuspected,
    String reason
) {
    public QuestionClassification {
        kind = kind == null ? QuestionKind.UNKNOWN : kind;
        reason = reason == null ? "" : reason;
    }
}
