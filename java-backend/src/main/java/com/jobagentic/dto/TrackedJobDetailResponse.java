package com.jobagentic.dto;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One tracked role in full: the same summary the list returns, plus the posting
 * text and the evaluation report itself, so a saved report can be re-opened
 * without rescoring it. Both extras are null until the role has been scored.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrackedJobDetailResponse {

    private TrackedJobResponse job;

    private String jobDescription;

    /** The saved report, exactly as it was stored, or null if never scored. */
    private JsonNode report;
}
