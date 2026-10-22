package com.jobagentic.dto;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * The answers a customer is willing to repeat on application forms.
 *
 * <p>Every field is optional here because an account starts empty. Completeness
 * is a separate, explicit question — see {@link ApplicationProfileResponse} —
 * and the automation engine will not run until the answers it needs are present.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApplicationProfileRequest {

    @Size(max = 120, message = "First name is too long")
    private String firstName;

    @Size(max = 120, message = "Last name is too long")
    private String lastName;

    @Size(max = 64, message = "Phone number is too long")
    private String phone;

    @Size(max = 255, message = "Location is too long")
    private String location;

    @Size(max = 500, message = "LinkedIn address is too long")
    private String linkedinUrl;

    @Size(max = 500, message = "GitHub address is too long")
    private String githubUrl;

    @Size(max = 500, message = "Website address is too long")
    private String websiteUrl;

    /** YES, NO or PREFER_NOT_TO_SAY. Validated as an enum by the service. */
    private String workAuthorized;

    /** YES, NO or PREFER_NOT_TO_SAY. Validated as an enum by the service. */
    private String requiresSponsorship;

    @Size(max = 120, message = "Salary expectation is too long")
    private String salaryExpectation;

    @Size(max = 120, message = "Notice period is too long")
    private String noticePeriod;

    @Size(max = 255, message = "That answer is too long")
    private String heardAboutUs;
}
