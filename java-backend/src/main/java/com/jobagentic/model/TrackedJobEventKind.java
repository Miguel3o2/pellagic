package com.jobagentic.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * What a {@link TrackedJobEvent} records.
 *
 * <p>Deliberately short. It grows when something new can actually happen to a
 * role, not in anticipation of it — the same reason the pipeline itself has six
 * statuses rather than twenty.
 *
 * <p>Stored as its name in a VARCHAR column, matching {@link TrackedJobStatus}.
 */
public enum TrackedJobEventKind {

    /** The role was first saved. {@code toStatus} carries the status it started in. */
    CREATED,

    /** The role moved along the pipeline. {@code fromStatus} and {@code toStatus} differ. */
    STATUS_CHANGE;

    public static Optional<TrackedJobEventKind> parse(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String wanted = value.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values())
            .filter(kind -> kind.name().equals(wanted))
            .findFirst();
    }

    public static String names() {
        return String.join(", ", Arrays.stream(values()).map(Enum::name).toList());
    }
}
