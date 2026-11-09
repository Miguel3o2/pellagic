package com.jobagentic.service.application;

import com.jobagentic.model.ApplicationAnswer;
import com.jobagentic.model.PacketChange;

import java.util.List;

/**
 * What the composer hands back to the application service.
 *
 * <p>A non-empty {@code validationViolations} list means the model's draft was
 * refused. In that case {@code resumeText} is the original resume and
 * {@code answers} is empty: a rejected draft is never partially used.
 */
public record ComposeResult(
    String resumeText,
    List<PacketChange> changes,
    List<ApplicationAnswer> answers,
    List<String> flags,
    List<String> validationViolations,
    String compositionStatus,
    String model,
    String promptVersion,
    String composerVersion,
    Integer tokenCost
) {

    public ComposeResult {
        changes = changes == null ? List.of() : List.copyOf(changes);
        answers = answers == null ? List.of() : List.copyOf(answers);
        flags = flags == null ? List.of() : List.copyOf(flags);
        validationViolations = validationViolations == null ? List.of() : List.copyOf(validationViolations);
    }
}
