package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * The sourcing panel's state: what is configured, what is in the shared feed,
 * and what this account has done with it.
 *
 * <p>{@code remainingUnmatched} is the honest answer to "is there more?". It
 * counts active postings this account has never decided about, so a person can
 * see that a match run has more to do without guessing from a page of results.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SourcingStatusResponse {

    private boolean enabled;

    private boolean schedulerEnabled;

    private boolean refreshing;

    private List<String> boards;

    private long activeJobs;

    private long savedMatches;

    private long skippedMatches;

    private long remainingUnmatched;

    /** Whether this account has a resume for matching and saving. */
    private boolean hasResume;

    /** Null until this process has completed a refresh. */
    private SourcingRefreshResponse lastRefresh;
}
