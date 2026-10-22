package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** One move in an application's history, oldest first. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApplicationRunEventResponse {

    /** PREPARED, CONFIRMED, SUBMITTED, FAILED or CANCELLED. */
    private String kind;

    /** Null on PREPARED, because nothing preceded it. */
    private String fromState;

    private String toState;

    private String detail;

    /** ISO-8601, as a wall clock. */
    private String at;
}
