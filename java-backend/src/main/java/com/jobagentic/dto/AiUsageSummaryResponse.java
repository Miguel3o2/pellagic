package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Account-scoped AI composition cost totals.
 *
 * <p>{@code allTime} and {@code thisMonth} use the same shape. A period reports
 * attempts separately from known tokens because a failed model call has no
 * measurable token count; hiding that difference would make the cost look
 * smaller than it is.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiUsageSummaryResponse {

    private Period allTime;

    private Period thisMonth;

    private List<AiUsageEventResponse> recent;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Period {

        private long attempts;

        private long composed;

        private long fallbacks;

        private long knownTokens;

        /** Attempts whose provider call failed before a token count was available. */
        private long unknownAttempts;

        private long estimatedCostMicros;
    }
}
