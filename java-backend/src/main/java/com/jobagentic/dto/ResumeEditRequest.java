package com.jobagentic.dto;

import com.jobagentic.model.JobPosting;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * "Rewrite this resume for this posting." Only used by the optional AI editor.
 *
 * <p>Bounded for the same reason as {@link EvaluationRequest}: this text is
 * forwarded to a model provider, so an unbounded body is both a cost and an
 * availability problem.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ResumeEditRequest {

    @NotBlank(message = "Resume text is required")
    @Size(max = 100_000, message = "Resume text is too long (limit 100,000 characters)")
    private String originalResume;

    @Size(max = 255, message = "Resume name is too long")
    private String resumeName;

    /**
     * Terms the posting asks for that the resume does not contain. A term here
     * is treated as having no implicit support unless the same term also appears
     * in {@link #partialSkills}; the editor can only omit it otherwise.
     */
    @NotNull(message = "Missing skills are required")
    @Size(max = 50, message = "Too many missing skills")
    private List<@NotBlank(message = "Skill name is required")
                 @Size(max = 100, message = "Skill name is too long") String> missingSkills;

    /**
     * Terms the report marks {@code PARTIAL}: a family cousin is present, so
     * there is adjacent work an edit could legitimately attach to. Optional for
     * older clients; when absent, those terms stay in the missing bucket and are
     * omitted rather than guessed at.
     */
    @Size(max = 50, message = "Too many related skills")
    private List<@NotBlank(message = "Skill name is required")
                 @Size(max = 100, message = "Skill name is too long") String> partialSkills;

    @NotBlank(message = "Job description is required")
    @Size(max = 100_000, message = "Job description is too long (limit 100,000 characters)")
    private String jobDescription;

    /**
     * The posting as a whole, not just its description. Optional, and only read
     * when the model's draft has to be thrown away: the deterministic editor
     * needs a posting to score against, and a bare description would score the
     * resume against a nameless job.
     */
    @Valid
    private JobPosting job;
}
