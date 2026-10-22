package com.jobagentic.dto;

import com.jobagentic.model.GapItem;
import com.jobagentic.model.ResumeChange;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ResumeEditResult {
    private String resumeName;
    private boolean needsEditing;
    private String verdict;
    private String reason;
    private String editedResume;
    private String cleanResume;
    private List<ResumeChange> changes;
    private int beforeOverall;
    private int afterOverall;
    private int improvement;
    private int coverageBefore;
    private int coverageAfter;
    private int coverageTotal;
    private List<String> unresolvedTerms;
    private List<GapItem> gaps;
    private List<String> notes;
}
