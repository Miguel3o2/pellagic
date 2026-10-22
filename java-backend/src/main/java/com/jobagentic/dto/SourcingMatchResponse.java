package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * What one bounded match run did.
 *
 * <p>The counts are separate on purpose. "Skipped" is not a failure: it means
 * the posting was scored honestly and did not clear the threshold. "Failed"
 * means the run could not finish that posting, and leaving it out of the
 * tracker is the correct outcome until the next run tries again.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SourcingMatchResponse {

    private int considered;

    private int saved;

    private int skipped;

    private int failed;

    private int minOverall;

    private String resumeName;

    private long remainingUnmatched;

    private String finishedAt;

    private List<String> messages;
}
