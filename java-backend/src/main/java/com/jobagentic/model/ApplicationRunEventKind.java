package com.jobagentic.model;

/** One move in an application run's history. */
public enum ApplicationRunEventKind {
    PREPARED,
    COMPOSED,
    COMPOSITION_FAILED,
    CONFIRMED,
    USER_EDITED_PACKET,
    SUBMITTED,
    FAILED,
    CANCELLED
}
