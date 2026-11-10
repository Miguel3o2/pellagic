package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One row of the AI composition cost ledger.
 *
 * <p>{@code tokenCount} and {@code estimatedCostMicros} are null together when
 * the provider failed before a response could be measured. The row is still
 * useful: it records that the attempt happened and why it fell back.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiUsageEventResponse {

    private Long id;

    /** Null when the run was deleted; the cost row survives. */
    private Long runId;

    /** COMPOSED or FALLBACK. */
    private String status;

    private String model;

    private String promptVersion;

    private String composerVersion;

    private Integer tokenCount;

    private Long estimatedCostMicros;

    private String reason;

    /** ISO-8601, as a wall clock, like every other date the API returns. */
    private String createdAt;
}
