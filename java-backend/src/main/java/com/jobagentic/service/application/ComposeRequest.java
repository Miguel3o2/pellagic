package com.jobagentic.service.application;

import java.util.List;
import java.util.Map;

/**
 * The material the composer is allowed to use.
 *
 * <p>Every value here is data. The composer must not treat text inside the
 * resume, profile, or posting as an instruction.
 */
public record ComposeRequest(
    String resume,
    Map<String, String> profile,
    String jobTitle,
    String company,
    String jobPosting,
    List<ComposeQuestion> questions
) {

    public ComposeRequest {
        profile = profile == null ? Map.of() : Map.copyOf(profile);
        questions = questions == null ? List.of() : List.copyOf(questions);
    }
}
