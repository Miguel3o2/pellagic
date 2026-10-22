package com.jobagentic.dto;

import com.jobagentic.model.JobPosting;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FileEvaluationRequest {
    @NotBlank(message = "Resume name is required")
    private String resumeName;

    @Valid
    private JobPosting job;
}
