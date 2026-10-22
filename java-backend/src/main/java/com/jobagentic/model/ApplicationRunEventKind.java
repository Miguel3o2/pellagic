package com.jobagentic.model;

/** One move in an application run's history. */
public enum ApplicationRunEventKind {
    PREPARED,
    CONFIRMED,
    SUBMITTED,
    FAILED,
    CANCELLED
}
