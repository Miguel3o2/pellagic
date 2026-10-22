package com.jobagentic.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * "Keep this resume on my account."
 *
 * <p>The text is stored exactly as sent — no trimming, no line-ending
 * rewriting — because it is a document the person owns and may have formatted
 * deliberately. The lengths match V6; without them an oversized body would fail
 * inside Hibernate as a 500 instead of a 400 that names the field.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SaveResumeRequest {

    /** A filename, for telling versions apart. Optional. */
    @Size(max = 255, message = "Resume name is too long")
    private String name;

    @NotBlank(message = "Resume text is required")
    @Size(max = 100_000, message = "Resume text is too long (limit 100,000 characters)")
    private String content;
}
