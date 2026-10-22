package com.jobagentic.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** One auditable edit: {@code add-term}, {@code canonicalize}, {@code reorder} or {@code ats-fix}. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ResumeChange {
    private String type;
    private String description;
    private String before;
    private String after;
}
