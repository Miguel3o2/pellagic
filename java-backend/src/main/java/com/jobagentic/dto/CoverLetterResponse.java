package com.jobagentic.dto;

import com.jobagentic.model.EvidenceRow;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CoverLetterResponse {

    /** The draft, as plain text, ready to copy or download. */
    private String letter;

    /** The requirement / resume-line pairs the letter is built from, in letter order. */
    private List<EvidenceRow> grounding;

    /**
     * Requirements the posting states that nothing in the resume answers. They
     * are kept out of the letter on purpose — a letter is the applicant's
     * argument, not an audit — but the screen shows them, because going in
     * unaware of your own gaps is worse than seeing them.
     */
    private List<String> omitted;

    private List<String> notes;
}
