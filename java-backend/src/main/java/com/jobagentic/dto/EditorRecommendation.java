package com.jobagentic.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.jobagentic.model.EditorTier;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One term's outcome from the AI editor's evidence gate.
 *
 * <p>The payload deliberately separates the deterministic score from the
 * suggestion. {@code scoreImpact} is the historical lift attached to a verified
 * term, not a change to the report the user is looking at; the report only moves
 * after the edited resume is applied and evaluated again. Suggested terms always
 * carry {@code scoreImpact: 0}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EditorRecommendation {

    private String keyword;
    private EditorTier tier;

    /** The label the web client can render without inventing its own wording. */
    private String label;

    /** Why the term landed in this tier, in plain language. */
    private String reason;

    private Stats stats;

    /** Historical score lift for a verified term; zero for every other tier. */
    private double scoreImpact;

    /** The model's bracketed phrase for this term, when it produced one. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String bracketedAddition;

    /** True when the resume has a related-but-not-exact term (report PARTIAL). */
    private boolean implicitSupport;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Stats {
        private int sampleSize;
        private Double observedLift;
        private int matchedSamples;
        private int missingSamples;
        private int minSamples;
        private int minGroup;
        private double minLift;
    }
}
