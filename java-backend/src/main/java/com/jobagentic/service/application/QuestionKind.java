package com.jobagentic.service.application;

/**
 * The kinds of question an application form can ask.
 *
 * <p>The last two are the ones that must never be treated as ordinary text:
 * sensitive questions need an explicit per-item confirmation, and legal
 * attestations need a user action rather than a model's checkbox.
 */
public enum QuestionKind {
    PROFILE_FACT,
    ELIGIBILITY,
    FREE_TEXT,
    SENSITIVE,
    LEGAL_ATTESTATION,
    FILE_UPLOAD,
    UNKNOWN
}
