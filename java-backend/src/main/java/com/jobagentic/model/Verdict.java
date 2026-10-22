package com.jobagentic.model;

import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Serialized lower-case so the JSON matches the TypeScript contract in
 * {@code src/types.ts} ({@code 'strong' | 'good' | 'fair' | 'weak'}). Without
 * this, Jackson writes the Java constant name and the report page's verdict
 * band silently renders empty.
 */
public enum Verdict {
    STRONG,
    GOOD,
    FAIR,
    WEAK;

    @JsonValue
    public String value() {
        return name().toLowerCase();
    }
}
