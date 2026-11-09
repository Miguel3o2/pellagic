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
 *
 * <p>The composer fields are additive. A packet written before the composer
 * existed still parses: the compact constructor turns missing lists into empty
 * lists, and the old constructor fills the new fields with neutral values.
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
    LocalDateTime preparedAt,
    List<PacketChange> changes,
    List<String> flags,
    String composerVersion,
    String model,
    String promptVersion,
    Integer tokenCost,
    LocalDateTime composedAt,
    String compositionStatus,
    List<String> validationViolations
) {

    public ApplicationPacket {
        answers = answers == null ? List.of() : answers.stream().filter(item -> item != null).toList();
        changes = changes == null ? List.of() : changes.stream().filter(item -> item != null).toList();
        flags = flags == null ? List.of() : flags.stream().filter(item -> item != null).toList();
        validationViolations = validationViolations == null
            ? List.of()
            : validationViolations.stream().filter(item -> item != null).toList();
    }

    /**
     * The deterministic packet constructor used before the composer existed.
     */
    public ApplicationPacket(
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
        this(trackedJobId, jobTitle, company, location, jobUrl, resumeId, resumeName,
            resumeContent, resumeHash, coverLetter, answers, channel, preparedAt,
            List.of(), List.of(), null, null, null, null, null, null, List.of());
    }

    /**
     * Returns a copy with updated answers. The caller re-serialises the result
     * and replaces the run's hash, so a confirmation can never silently ride on
     * the old packet hash.
     */
    public ApplicationPacket withAnswers(List<ApplicationAnswer> updated) {
        return new ApplicationPacket(
            trackedJobId, jobTitle, company, location, jobUrl, resumeId, resumeName,
            resumeContent, resumeHash, coverLetter, updated, channel, preparedAt,
            changes, flags, composerVersion, model, promptVersion, tokenCost, composedAt,
            compositionStatus, validationViolations);
    }
}
