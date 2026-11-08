package com.jobagentic.service.application;

import java.util.List;

/**
 * One drafted answer before it is frozen into an application packet.
 *
 * <p>{@code explicitlyConfirmed} is set only by a user action in the review
 * screen. It is not something the model can assert on its own.
 */
public record AnswerDraft(
    String question,
    String answer,
    AnswerSource source,
    List<String> evidence,
    double confidence,
    QuestionKind questionKind,
    boolean explicitlyConfirmed
) {
    public AnswerDraft {
        evidence = evidence == null ? List.of() : evidence.stream().filter(e -> e != null).toList();
    }
}
