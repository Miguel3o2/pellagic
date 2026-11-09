package com.jobagentic.service.application;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * The model's raw JSON, before any guardrail has touched it.
 *
 * <p>This type exists only at the boundary. It is deliberately permissive:
 * unknown fields are ignored so a provider that adds metadata does not break
 * composition, and every field may be missing. The composer treats every value
 * as untrusted and rebuilds the packet from the original resume.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ComposedDraft(
    String resumeText,
    List<DraftChange> changes,
    List<DraftAnswer> answers,
    List<String> flags,
    List<String> unsupportedRequests
) {

    public ComposedDraft {
        changes = changes == null ? List.of() : changes;
        answers = answers == null ? List.of() : answers;
        flags = flags == null ? List.of() : flags;
        unsupportedRequests = unsupportedRequests == null ? List.of() : unsupportedRequests;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DraftChange(
        String kind,
        String before,
        String after,
        String evidence,
        Double confidence,
        Boolean requiresUserAcceptance
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DraftAnswer(
        String question,
        String answer,
        String source,
        List<String> evidence,
        Double confidence,
        String questionKind,
        Boolean requiresUserReview
    ) {

        public DraftAnswer {
            evidence = evidence == null ? List.of() : evidence;
        }
    }
}
