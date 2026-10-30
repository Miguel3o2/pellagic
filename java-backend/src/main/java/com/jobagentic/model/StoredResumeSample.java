package com.jobagentic.model;

import java.util.List;

/**
 * The encrypted-at-rest record for one consented resume submission.
 *
 * <p>Only the corpus store and an operator export need this type. It is never
 * returned by an API. The raw text is encrypted with AES-GCM before it reaches
 * disk; the surrounding metadata is the minimum needed to interpret the sample
 * later.
 */
public record StoredResumeSample(
    int version,
    String sampleId,
    String submittedAt,
    String consentSubjectHash,
    String consentVersion,
    String source,
    String resumeText,
    String resumeSha256,
    String jobTitle,
    String jobDomain,
    String jobSeniority,
    int overall,
    String verdict,
    int wordCount,
    List<KeywordObservation> keywords
) {
}
