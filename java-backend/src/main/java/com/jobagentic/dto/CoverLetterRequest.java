package com.jobagentic.dto;

import com.jobagentic.model.EvaluationReport;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * The evaluation to write from, plus the name to sign with. The report is
 * supplied by the client because it is the client that holds it — a report only
 * reaches the server when the person chooses to save the role.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CoverLetterRequest {

    @NotNull(message = "A report is required")
    @Valid
    private EvaluationReport report;

    @Size(max = 200, message = "Name is too long")
    private String candidateName;
}
