package com.jobagentic.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * The pair of documents sent to the optional AI suggestion endpoint.
 *
 * <p>Validated rather than read out of a map: a missing field used to reach the
 * prompt builder as {@code null}, and an oversized one was forwarded to the
 * provider. Both are now a 400 naming the field.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ImprovementSuggestionsRequest {

    @NotBlank(message = "Resume text is required")
    @Size(max = 100_000, message = "Resume text is too long (limit 100,000 characters)")
    private String resume;

    @NotBlank(message = "Job description is required")
    @Size(max = 100_000, message = "Job description is too long (limit 100,000 characters)")
    private String jobDescription;
}
