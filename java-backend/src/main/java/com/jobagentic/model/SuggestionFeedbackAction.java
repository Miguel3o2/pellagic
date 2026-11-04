package com.jobagentic.model;

/**
 * What a person did with an AI suggestion.
 *
 * <p>This is feedback about the suggestion, not evidence that the keyword
 * improves a score. It is stored separately from {@code KeywordObservation}
 * rows so an accepted suggestion can never be mistaken for a measured lift.
 */
public enum SuggestionFeedbackAction {
    ACCEPTED,
    REJECTED,
    EDITED
}
