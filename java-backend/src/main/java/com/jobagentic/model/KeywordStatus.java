package com.jobagentic.model;

import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Serialized lower-case so the JSON matches the TypeScript contract in
 * {@code src/types.ts} ({@code 'matched' | 'partial' | 'missing'}), which is
 * also the CSS class the keyword chips are styled by.
 */
public enum KeywordStatus {
    MATCHED,
    PARTIAL,
    MISSING;

    @JsonValue
    public String value() {
        return name().toLowerCase();
    }
}
