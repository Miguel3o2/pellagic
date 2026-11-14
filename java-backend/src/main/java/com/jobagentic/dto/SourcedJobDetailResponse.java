package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One posting with its full text and the reason for this account's decision.
 * The feed's summary is embedded rather than duplicated so the two cannot
 * disagree about the score or the saved link.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SourcedJobDetailResponse {

    private SourcedJobSummaryResponse job;

    /** Plain text, HTML already stripped. */
    private String description;

    /** Why a match run passed it over, or null when it was saved or unseen. */
    private String matchReason;

    /** False once the board stops listing it; the row is kept as history. */
    private boolean active;

    /**
     * True when this account reported the posting as closed. The feed already
     * hides it; the flag lets the detail panel say why and offer an undo.
     */
    private boolean reportedExpired;
}
