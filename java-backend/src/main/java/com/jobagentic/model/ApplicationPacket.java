package com.jobagentic.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Everything an application will send, frozen at the moment it was prepared.
 *
 * <p>This object is serialised once, stored, and never rebuilt. That is the
 * whole point: a resume edited tomorrow, a role retitled, or a cover letter
 * regenerated must not change what an approval from today refers to. The
 * packet's hash is what the customer approves, and the same hash is what the
 * run records.
 *
 * <p>{@code resumeContent} is the full text, not a reference, for the same
 * reason. Pruning the resume version later cannot alter the record of what was
 * sent.
 */
public record ApplicationPacket(
    Long trackedJobId,
    String jobTitle,
    String company,
    String location,
    String jobUrl,
    Long resumeId,
    String resumeName,
    String resumeContent,
    String resumeHash,
    String coverLetter,
    List<ApplicationAnswer> answers,
    String channel,
    LocalDateTime preparedAt
) {
}
