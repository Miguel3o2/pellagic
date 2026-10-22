package com.jobagentic.model;

import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Serialized lower-case to match the TypeScript contract in
 * {@code src/types.ts} ({@code 'skills' | 'experience' | ...}).
 */
public enum AxisKey {
    SKILLS,
    EXPERIENCE,
    STACK,
    SENIORITY,
    DOMAIN;

    @JsonValue
    public String value() {
        return name().toLowerCase();
    }
}
