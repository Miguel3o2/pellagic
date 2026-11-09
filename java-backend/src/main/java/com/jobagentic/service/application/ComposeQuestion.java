package com.jobagentic.service.application;

import java.util.List;

/**
 * One likely form question the composer may answer.
 *
 * <p>{@code profileKey} is set only for questions whose answer must come from
 * the saved profile. The composer overrides any model text for those questions
 * with the profile value, so salary, work authorization, and sponsorship can
 * never be guessed.
 */
public record ComposeQuestion(
    String question,
    String inputType,
    List<String> options,
    boolean required,
    QuestionKind kind,
    String profileKey
) {

    public ComposeQuestion {
        options = options == null ? List.of() : List.copyOf(options);
        kind = kind == null ? QuestionKind.UNKNOWN : kind;
    }
}
