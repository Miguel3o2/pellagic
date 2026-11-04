package com.jobagentic.model;

/**
 * The four outcomes of the AI editor's evidence gate.
 *
 * <p>{@link #MATCHED} is the existing report state: the term is already in the
 * resume, so the deterministic scorer gives it full credit and the editor has
 * nothing to add. {@link #VERIFIED} and {@link #SUGGESTED} are the two editable
 * states. {@link #OMITTED} is the honesty guard: no adjacent evidence, or enough
 * samples with no measured lift.
 *
 * <p>Serialized with the enum's constant name so the TypeScript contract can use
 * the same uppercase union. The report's existing {@code KeywordStatus} stays
 * lower-case because it is also used as a CSS class.
 */
public enum EditorTier {
    MATCHED,
    VERIFIED,
    SUGGESTED,
    OMITTED
}
