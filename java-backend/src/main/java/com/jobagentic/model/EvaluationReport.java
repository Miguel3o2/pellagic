package com.jobagentic.model;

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
}
