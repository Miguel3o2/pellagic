package com.jobagentic.service.application;

import java.util.List;

/**
 * The deterministic result of checking a draft.
 *
 * <p>{@code valid} is false when any violation is present. Flags are advisory
 * to the review screen but blocking to automatic submission.
 */
public record ValidationResult(boolean valid, List<String> violations, List<String> flags) {

    public ValidationResult {
        violations = violations == null ? List.of() : List.copyOf(violations);
        flags = flags == null ? List.of() : List.copyOf(flags);
    }

    public boolean hasFlag(String flag) {
        return flags.contains(flag);
    }
}
