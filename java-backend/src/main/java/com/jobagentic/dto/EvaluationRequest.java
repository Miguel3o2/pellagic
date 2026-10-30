package com.jobagentic.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jobagentic.model.JobPosting;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * A resume and the posting to score it against.
 *
 * <p>The size ceilings are not decoration. Without them a caller can post an
 * arbitrarily large document, and the scorer walks every character of it — so a
 * single request is a denial of service. The limits are far above a real resume
 * (a long one is about 8,000 characters) and comfortably above a pasted job
 * description.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EvaluationRequest {

    /** Roughly 40 pages of text. */
    public static final int MAX_RESUME_CHARS = 100_000;

    /** The same ceiling the tracker column allows. */
    public static final int MAX_DESCRIPTION_CHARS = 100_000;

    @NotBlank(message = "Resume text is required")
    @Size(max = MAX_RESUME_CHARS, message = "Resume text is too long (limit 100,000 characters)")
    private String resumeText;

    @NotBlank(message = "Resume name is required")
    @Size(max = 255, message = "Resume name is too long (limit 255 characters)")
    private String resumeName;

    @NotNull(message = "A job posting is required")
    @Valid
    private JobPosting job;

    /**
     * Explicit opt-in for the training corpus.
     *
     * <p>False by default, and the only value that causes a write. The
     * evaluation itself is identical either way; this flag controls whether
     * the resume text is stored, encrypted, for later keyword analysis.
     */
    @Builder.Default
    private boolean consentToTraining = false;

    /**
     * A one-way hash of the signed-in account, set by the controller after the
     * request is authenticated. It is never accepted from the request body; its
     * only purpose is to let account deletion remove that person's consented
     * samples without keeping their email in the corpus.
     */
    @JsonIgnore
    private String consentSubjectHash;
}
