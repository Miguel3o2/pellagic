package com.jobagentic.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * "Score some new postings against my resume."
 *
 * <p>The batch is deliberately bounded. Scoring is cheap, but saving a role is
 * a real row in the tracker, and an unbounded run could turn one request into
 * hundreds of rows. The defaults are the same threshold the automation engine
 * uses, so a role that enters the tracker through matching is one the engine
 * would consider.
 *
 * <p>{@code rescoreSkipped} is how a person asks again after editing their
 * resume. Saved decisions are never re-scored by it.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SourcingMatchRequest {

    @Min(value = 1, message = "Match at least one posting")
    @Max(value = 100, message = "Match at most 100 postings at a time")
    private Integer limit;

    @Min(value = 0, message = "Minimum score cannot be negative")
    @Max(value = 100, message = "Minimum score cannot exceed 100")
    private Integer minOverall;

    private Boolean rescoreSkipped;
}
