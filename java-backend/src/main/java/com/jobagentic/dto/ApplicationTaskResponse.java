package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** One automation task as the queue shows it. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApplicationTaskResponse {

    private Long id;

    private Long trackedJobId;

    /** Read from the saved role so a queue row does not need a second request. */
    private String jobTitle;

    /** Read from the saved role so a queue row does not need a second request. */
    private String company;

    private String jobUrl;

    /** Null on a skipped task, because no packet was prepared. */
    private Long runId;

    private String channel;

    /** PENDING_APPROVAL, QUEUED, CLAIMED, SUBMITTED, FAILED, BLOCKED or SKIPPED. */
    private String state;

    private int attempts;

    /** Why the last attempt did not produce a submission. */
    private String lastError;

    /** Set while a browser holds the task. */
    private String leaseUntil;

    private String createdAt;

    private String updatedAt;
}
