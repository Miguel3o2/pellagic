package com.jobagentic.model;

/**
 * One de-identified keyword observation from a consented evaluation.
 *
 * <p>This is deliberately separate from {@link StoredResumeSample}: the raw
 * resume text is encrypted, while these rows contain only the keyword, its
 * status, the score it contributed to, and coarse posting context. They are
 * what the effectiveness analysis reads, so training code never needs to
 * decrypt a resume.
 *
 * <p>{@code resumeSha256} is a hash, not the resume. It lets an offline job
 * de-duplicate repeated submissions without keeping another copy of the text.
 */
public record KeywordObservation(
    String sampleId,
    String submittedAt,
    String consentSubjectHash,
    String resumeSha256,
    String term,
    String family,
    String status,
    int overall,
    String verdict,
    String jobTitle,
    String jobDomain,
    String jobSeniority
) {
}
