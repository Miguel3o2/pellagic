package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * "Move this role along." The status is required because that is the point of
 * the call; notes are optional and, when present, replace whatever was there
 * (an empty string clears them).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateTrackedJobRequest {

    @NotBlank(message = "A status is required")
    @Size(max = 32, message = "Status is too long")
    private String status;

    @Size(max = 4000, message = "Notes are too long (limit 4,000 characters)")
    private String notes;
}
