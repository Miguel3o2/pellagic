package com.jobagentic.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * Where a tracked role stands. The pipeline is deliberately short and linear:
 * a saved role becomes applied, then moves through interviewing to an offer or
 * a rejection, and anything finished is archived rather than deleted so the
 * history stays readable.
 *
 * Stored as its name (a VARCHAR column), matching how {@code User.provider} is
 * kept as a plain string.
 */
public enum TrackedJobStatus {
    SAVED,
    APPLIED,
    INTERVIEWING,
    OFFER,
    REJECTED,
    ARCHIVED;

    /**
     * The status a client sent, if it names a real one. Case-insensitive, and
     * tolerant of the label spelling ("Offer received" is not a status name, so
     * only the enum names count).
     */
    public static Optional<TrackedJobStatus> parse(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String wanted = value.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values())
            .filter(status -> status.name().equals(wanted))
            .findFirst();
    }

    public static String names() {
        return String.join(", ", Arrays.stream(values()).map(Enum::name).toList());
    }
}
