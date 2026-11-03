package com.jobagentic.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EvaluationReport {
    private String id;
    private String createdAt;
    private JobPosting job;
    private String resumeName;
    private int overall;
    private int confidence;
    private Verdict verdict;
    private List<AxisScore> axes;
    private List<KeywordHit> keywords;
    private List<EvidenceRow> evidence;
    private List<AtsCheck> ats;
    private List<ActionItem> actions;
    private List<String> notes;

    /**
     * True only when the caller explicitly consented and the sample was actually
     * stored. It travels with a saved tracker report so a later status change
     * can tell whether outcome evidence may be recorded for it.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Boolean consentToTraining;

    /**
     * Optional second opinion from the cross-encoder sidecar. Null means the
     * sidecar is off, unreachable, or declined the input; the deterministic
     * overall and verdict are authoritative either way.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private RerankerSignal reranker;
}
