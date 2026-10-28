package com.jobagentic.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * The text and filename for a generated resume document.
 *
 * <p>These endpoints used to take an unbounded {@code Map<String,String>}, so a
 * caller could hand PDFBox or POI a body far larger than any resume. The request
 * size filter stopped the worst of it, but the work is still proportional to the
 * text. Bounding the DTO produces a field-level 400 before either generator is
 * called.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DocumentRequest {

    @NotBlank(message = "Resume text is required")
    @Size(max = 100_000, message = "Resume text is too long (limit 100,000 characters)")
    private String resumeText;

    @Size(max = 255, message = "Resume name is too long")
    private String resumeName;
}
