package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * The profile as the account and the extension see it.
 *
 * <p>{@code complete} is the extension's gate. It is computed from the answers a
 * form cannot proceed without, and {@code missing} names them in the customer's
 * language, so an empty queue can explain itself instead of looking broken.
 *
 * <p>Email and name are read-only here: they belong to the account, and copying
 * them into a second row would create two versions that can disagree.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApplicationProfileResponse {

    private boolean complete;

    /** Human labels for the answers still needed, in the order they are asked. */
    private List<String> missing;

    private String email;

    private String name;

    private String firstName;

    private String lastName;

    private String phone;

    private String location;

    private String linkedinUrl;

    private String githubUrl;

    private String websiteUrl;

    /** YES, NO or PREFER_NOT_TO_SAY. */
    private String workAuthorized;

    /** YES, NO or PREFER_NOT_TO_SAY. */
    private String requiresSponsorship;

    private String salaryExpectation;

    private String noticePeriod;

    private String heardAboutUs;

    private String updatedAt;
}
