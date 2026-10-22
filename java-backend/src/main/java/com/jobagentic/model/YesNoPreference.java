package com.jobagentic.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * A three-state answer: yes, no, or deliberately not said.
 *
 * <p>Not a boolean, because "prefer not to say" is not "no". Collapsing it would
 * make the product state something the customer did not, on a question where the
 * difference matters.
 */
public enum YesNoPreference {
    YES,
    NO,
    PREFER_NOT_TO_SAY;

    public static Optional<YesNoPreference> parse(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        String wanted = value.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values())
            .filter(item -> item.name().equals(wanted))
            .findFirst();
    }

    public static String names() {
        return String.join(", ", Arrays.stream(values()).map(Enum::name).toList());
    }
}
