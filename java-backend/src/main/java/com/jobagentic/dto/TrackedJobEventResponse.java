package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One line of a tracked role's history, as the timeline shows it.
 *
 * <p>No id: the timeline is read as a whole and in order, so an identifier would
 * be a field nobody can use.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrackedJobEventResponse {

    /** CREATED or STATUS_CHANGE. */
    private String kind;

    /** Null on CREATED, because nothing preceded it. */
    private String fromStatus;

    private String toStatus;

    private String note;

    /** When it happened, ISO-8601, as a wall clock the way the other dates are. */
    private String at;
}
