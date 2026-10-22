package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * The result of one ingestion pass.
 *
 * <p>A partial pass is still a successful response. One provider being down
 * does not invalidate the postings read from the others, and the errors list is
 * how the operator sees which board needs attention. An empty list means every
 * configured board answered.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SourcingRefreshResponse {

    private String startedAt;

    private String finishedAt;

    private int boardsAttempted;

    private int boardsSucceeded;

    private int jobsSeen;

    private int jobsCreated;

    private int jobsUpdated;

    private int jobsDeactivated;

    private long activeJobs;

    private long durationMs;

    private List<String> errors;
}
