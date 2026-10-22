package com.jobagentic.dto;

import com.jobagentic.model.EvaluationReport;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** The evaluation to build an interview sheet from. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InterviewPrepRequest {

    @NotNull(message = "A report is required")
    @Valid
    private EvaluationReport report;
}
