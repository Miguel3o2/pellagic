package com.jobagentic.dto;

import com.jobagentic.model.EditorTier;
import com.jobagentic.model.SuggestionFeedbackAction;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * The person's decision about the AI suggestions they were shown.
 *
 * <p>Only {@code VERIFIED} and {@code SUGGESTED} terms are reviewable. The
 * payload carries the evidence the panel displayed so the feedback row can be
 * interpreted later without guessing what the gate said at the time.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SuggestionFeedbackRequest {

    @NotNull(message = "A feedback action is required")
    private SuggestionFeedbackAction action;

    /**
     * Explicit opt-in. Feedback is not stored unless this is true and the
     * encrypted corpus is configured.
     */
    private boolean consentToTraining;

    @Size(max = 255, message = "Job title is too long")
    private String jobTitle;

    @Size(max = 255, message = "Company is too long")
    private String jobCompany;

    @Size(max = 255, message = "Job domain is too long")
    private String jobDomain;

    @Size(max = 64, message = "Seniority is too long")
    private String jobSeniority;

    @Valid
    @NotEmpty(message = "At least one suggestion is required")
    @Size(max = 50, message = "Too many suggestions in one feedback event")
    private List<Item> recommendations;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Item {

        @NotBlank(message = "Suggestion keyword is required")
        @Size(max = 100, message = "Suggestion keyword is too long")
        private String keyword;

        @NotNull(message = "Suggestion tier is required")
        private EditorTier tier;

        @Min(value = 0, message = "Sample size cannot be negative")
        private int sampleSize;

        private Double observedLift;

        @Min(value = 0, message = "Matched sample count cannot be negative")
        private int matchedSamples;

        @Min(value = 0, message = "Missing sample count cannot be negative")
        private int missingSamples;
    }
}
