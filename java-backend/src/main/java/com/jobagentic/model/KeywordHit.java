package com.jobagentic.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One skill the posting asks for, and what the resume has to say about it.
 *
 * <p>{@code evidence} is the sentence the term was found in, and it is genuinely
 * absent when the term is not in the resume at all — not an empty string. It is
 * annotated so that absence is written as a missing key rather than as
 * {@code "evidence": null}, because the TypeScript scorer in
 * {@code src/lib/evaluate.ts} leaves an undefined evidence out of its output
 * entirely. A stored report and a locally-scored one have to be the same bytes,
 * so the two have to make the same choice here.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KeywordHit {
    private String term;
    private String family;
    private KeywordStatus status;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String evidence;
}
