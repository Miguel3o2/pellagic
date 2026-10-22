package com.jobagentic.service;

import com.jobagentic.dto.ApplicationProfileRequest;
import com.jobagentic.dto.ApplicationProfileResponse;
import com.jobagentic.model.ApplicationProfile;
import com.jobagentic.model.User;
import com.jobagentic.model.YesNoPreference;
import com.jobagentic.repository.ApplicationProfileRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * The applicant's form answers, kept as the applicant wrote them.
 *
 * <p>The service normalises whitespace and addresses; it does not complete
 * anything. A blank answer stays blank and makes the profile incomplete, which
 * is the signal the automation engine reads. Filling a gap with a plausible
 * value here would be the exact failure this table exists to prevent.
 */
@Service
public class ApplicationProfileService {

    private final ApplicationProfileRepository repository;

    public ApplicationProfileService(ApplicationProfileRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public ApplicationProfileResponse get(User user) {
        return toResponse(getOrCreate(user.getId()), user);
    }

    @Transactional
    public ApplicationProfileResponse update(User user, ApplicationProfileRequest request) {
        ApplicationProfile profile = getOrCreate(user.getId());
        profile.setFirstName(text(request.getFirstName(), 120, "First name"));
        profile.setLastName(text(request.getLastName(), 120, "Last name"));
        profile.setPhone(text(request.getPhone(), 64, "Phone number"));
        profile.setLocation(text(request.getLocation(), 255, "Location"));
        profile.setLinkedinUrl(url(request.getLinkedinUrl(), "LinkedIn address"));
        profile.setGithubUrl(url(request.getGithubUrl(), "GitHub address"));
        profile.setWebsiteUrl(url(request.getWebsiteUrl(), "Website address"));
        profile.setWorkAuthorized(preference(request.getWorkAuthorized(), "Work authorization"));
        profile.setRequiresSponsorship(preference(request.getRequiresSponsorship(), "Sponsorship"));
        profile.setSalaryExpectation(text(request.getSalaryExpectation(), 120, "Salary expectation"));
        profile.setNoticePeriod(text(request.getNoticePeriod(), 120, "Notice period"));
        profile.setHeardAboutUs(text(request.getHeardAboutUs(), 255, "That answer"));
        return toResponse(repository.saveAndFlush(profile), user);
    }

    private ApplicationProfile getOrCreate(Long userId) {
        return repository.findByUserId(userId).orElseGet(() -> repository.saveAndFlush(
            ApplicationProfile.builder().userId(userId).build()));
    }

    private ApplicationProfileResponse toResponse(ApplicationProfile profile, User user) {
        List<String> missing = new ArrayList<>();
        if (blank(profile.getFirstName())) {
            missing.add("First name");
        }
        if (blank(profile.getLastName())) {
            missing.add("Last name");
        }
        if (blank(profile.getPhone())) {
            missing.add("Phone number");
        }
        if (blank(profile.getLocation())) {
            missing.add("Location");
        }
        if (blank(profile.getWorkAuthorized())) {
            missing.add("Work authorization");
        }
        if (blank(profile.getRequiresSponsorship())) {
            missing.add("Sponsorship");
        }

        return ApplicationProfileResponse.builder()
            .complete(missing.isEmpty())
            .missing(missing)
            .email(user.getEmail())
            .name(user.getName())
            .firstName(profile.getFirstName())
            .lastName(profile.getLastName())
            .phone(profile.getPhone())
            .location(profile.getLocation())
            .linkedinUrl(profile.getLinkedinUrl())
            .githubUrl(profile.getGithubUrl())
            .websiteUrl(profile.getWebsiteUrl())
            .workAuthorized(profile.getWorkAuthorized())
            .requiresSponsorship(profile.getRequiresSponsorship())
            .salaryExpectation(profile.getSalaryExpectation())
            .noticePeriod(profile.getNoticePeriod())
            .heardAboutUs(profile.getHeardAboutUs())
            .updatedAt(profile.getUpdatedAt() == null ? null : profile.getUpdatedAt().toString())
            .build();
    }

    private static String text(String value, int max, String label) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > max) {
            throw new IllegalArgumentException(label + " is too long.");
        }
        return trimmed;
    }

    private static String url(String value, String label) {
        String text = text(value, 500, label);
        if (text == null) {
            return null;
        }
        // A bare "linkedin.com/in/..." is a URL in the customer's head. Adding
        // the scheme is a formatting fix, not an invented fact.
        if (!text.matches("(?i)^https?://.*")) {
            text = "https://" + text;
        }
        if (text.length() > 500) {
            throw new IllegalArgumentException(label + " is too long.");
        }
        return text;
    }

    private static String preference(String value, String label) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return YesNoPreference.parse(value)
            .orElseThrow(() -> new IllegalArgumentException(
                label + " must be one of " + YesNoPreference.names() + "."))
            .name();
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
