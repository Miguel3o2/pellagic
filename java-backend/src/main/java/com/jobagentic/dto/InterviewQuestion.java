package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InterviewQuestion {

    /** The prompt to be ready for. Its subject is {@link #requirement}, shown above it. */
    private String question;

    /** The posting line it came from, verbatim, so the framing can be checked. */
    private String requirement;

    /** The resume line that already answers it, or null when nothing does. */
    private String evidence;

    /** "covered" when the resume carries an answer, "open" when nothing does. */
    private String readiness;

    /** What a good answer has to contain, or what to decide before the interview. */
    private String note;
}
