package com.jobagentic.dto;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * "Save this role." Everything except the identity is optional, so the same
 * request serves a role saved before it has been scored and one saved from a
 * finished report.
 *
 * <p>Saving the same posting twice refreshes the existing row rather than
 * adding a second, matching on {@code jobUrl} when there is one and on
 * title + company otherwise.
 *
 * <p>The lengths match the columns in V3. Without them an oversized value fails
 * inside Hibernate as a 500; with them it is a 400 that names the field.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SaveTrackedJobRequest {

    @Size(max = 255, message = "Job title is too long")
    private String jobTitle;

    @Size(max = 255, message = "Company is too long")
    private String company;

    @Size(max = 255, message = "Location is too long")
    private String location;

    @Size(max = 1024, message = "Job URL is too long")
    private String jobUrl;

    @Size(max = 100_000, message = "Job description is too long (limit 100,000 characters)")
    private String jobDescription;

    /**
     * LIBRARY, PASTED, EVALUATION, SOURCED, LINKEDIN, INDEED, GLASSDOOR,
     * JOBSTREET, IMPORTED, CAPTURED or OTHER. Defaults to PASTED.
     */
    @Size(max = 32, message = "Source is too long")
    private String source;

    /** True when the source labelled the posting an easy apply. */
    private Boolean easyApply;

    /** The date the source said the role was posted, in ISO form. */
    private LocalDate postedAt;

    @Size(max = 255, message = "Resume name is too long")
    private String resumeName;

    /** Defaults to SAVED; must name a {@code TrackedJobStatus} when set. */
    @Size(max = 32, message = "Status is too long")
    private String status;

    @Size(max = 4000, message = "Notes are too long (limit 4,000 characters)")
    private String notes;

    /**
     * The report to attach, when the role has just been scored. Stored as sent
     * and replayed as sent, so history does not depend on the report's current
     * shape.
     *
     * <p>Its serialized size is checked in the service rather than here: a size
     * annotation on a tree would measure the object graph, not the JSON.
     */
    private JsonNode report;
}
