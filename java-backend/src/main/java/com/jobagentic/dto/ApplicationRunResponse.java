package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One application run as a list shows it. The packet stays out of the list: a
 * packet carries a full resume, and a list of twenty should not.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApplicationRunResponse {

    private Long id;

    private Long trackedJobId;

    private String jobTitle;

    private String company;

    private String jobUrl;

    /** EXTENSION. */
    private String channel;

    /** PREPARED, CONFIRMED, SUBMITTED, FAILED or CANCELLED. */
    private String state;

    /** Zero for the first attempt; one more per failed or cancelled try. */
    private int attempt;

    private String packetHash;

    private Long resumeId;

    private String resumeName;

    private String failureReason;

    /** ISO-8601, as a wall clock, like every other date the API returns. */
    private String createdAt;

    private String confirmedAt;

    private String submittedAt;
}
