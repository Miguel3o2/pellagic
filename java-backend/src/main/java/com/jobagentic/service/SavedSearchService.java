package com.jobagentic.service;

import com.jobagentic.dto.SaveSavedSearchRequest;
import com.jobagentic.dto.SavedSearchResponse;
import com.jobagentic.model.SavedSearch;
import com.jobagentic.repository.SavedSearchRepository;
import com.jobagentic.service.sourcing.SourcingFields;
import com.jobagentic.util.Timestamps;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;

/**
 * Saved views of the public feed, and the switch that emails them.
 *
 * <p>The validation is deliberately the feed's own validation. A saved search
 * that stores a work mode or a currency the feed rejects would fail on every
 * digest run, and the person would see a broken email rather than the error at
 * the moment they saved it. Reusing {@link SourcingService}'s normalisers keeps
 * the two paths from drifting apart.
 */
@Service
public class SavedSearchService {

    /** A person can keep more views than they will read; twenty is a sane ceiling. */
    static final int MAX_PER_USER = 20;

    private static final int MAX_NAME = 80;
    private static final int MAX_QUERY = 200;
    private static final int MAX_LOCATION = 120;

    private final SavedSearchRepository savedSearches;
    private final SecureRandom random = new SecureRandom();

    public SavedSearchService(SavedSearchRepository savedSearches) {
        this.savedSearches = savedSearches;
    }

    @Transactional(readOnly = true)
    public List<SavedSearchResponse> list(Long userId) {
        return savedSearches.findByUserIdOrderByCreatedAtDesc(userId).stream()
            .map(SavedSearchService::toResponse)
            .toList();
    }

    @Transactional
    public SavedSearchResponse create(Long userId, SaveSavedSearchRequest request) {
        if (savedSearches.countByUserId(userId) >= MAX_PER_USER) {
            throw new IllegalArgumentException("You can keep up to " + MAX_PER_USER
                + " saved searches. Delete one before adding another.");
        }
        Validated validated = validate(request);
        SavedSearch saved = SavedSearch.builder()
            .userId(userId)
            .name(validated.name())
            .query(validated.query())
            .provider(validated.provider())
            .location(validated.location())
            .workMode(validated.workMode())
            .postedWithinDays(validated.postedWithinDays())
            .salaryOnly(validated.salaryOnly())
            .minSalary(validated.minSalary())
            .salaryCurrency(validated.salaryCurrency())
            .digestEnabled(request.getDigestEnabled() == null || request.getDigestEnabled())
            .digestToken(newToken())
            .build();
        return toResponse(savedSearches.save(saved));
    }

    @Transactional
    public SavedSearchResponse update(Long userId, Long id, SaveSavedSearchRequest request) {
        SavedSearch saved = savedSearches.findByIdAndUserId(id, userId).orElse(null);
        if (saved == null) {
            return null;
        }
        Validated validated = validate(request);
        boolean wasEnabled = saved.isDigestEnabled();
        boolean enabled = request.getDigestEnabled() == null
            ? wasEnabled
            : request.getDigestEnabled();

        saved.setName(validated.name());
        saved.setQuery(validated.query());
        saved.setProvider(validated.provider());
        saved.setLocation(validated.location());
        saved.setWorkMode(validated.workMode());
        saved.setPostedWithinDays(validated.postedWithinDays());
        saved.setSalaryOnly(validated.salaryOnly());
        saved.setMinSalary(validated.minSalary());
        saved.setSalaryCurrency(validated.salaryCurrency());
        saved.setDigestEnabled(enabled);
        if (enabled && !wasEnabled) {
            // Turning the email back on should start from now, not replay the
            // weeks it was off as one surprise digest.
            saved.setLastDigestAt(Timestamps.now());
        }
        return toResponse(savedSearches.save(saved));
    }

    @Transactional
    public boolean delete(Long userId, Long id) {
        SavedSearch saved = savedSearches.findByIdAndUserId(id, userId).orElse(null);
        if (saved == null) {
            return false;
        }
        savedSearches.delete(saved);
        return true;
    }

    /**
     * The unsubscribe link's capability. It only turns the email off; the view
     * stays, because a person who wants fewer emails has not asked to lose the
     * search.
     */
    @Transactional
    public boolean unsubscribe(String token) {
        String value = SourcingFields.trimToNull(token);
        if (value == null) {
            return false;
        }
        SavedSearch saved = savedSearches.findByDigestToken(value).orElse(null);
        if (saved == null) {
            return false;
        }
        if (saved.isDigestEnabled()) {
            saved.setDigestEnabled(false);
            savedSearches.save(saved);
        }
        return true;
    }

    static SavedSearchResponse toResponse(SavedSearch saved) {
        return SavedSearchResponse.builder()
            .id(saved.getId())
            .name(saved.getName())
            .query(saved.getQuery())
            .provider(saved.getProvider())
            .location(saved.getLocation())
            .workMode(saved.getWorkMode())
            .postedWithinDays(saved.getPostedWithinDays())
            .salaryOnly(saved.isSalaryOnly())
            .minSalary(saved.getMinSalary())
            .salaryCurrency(saved.getSalaryCurrency())
            .digestEnabled(saved.isDigestEnabled())
            .lastDigestAt(saved.getLastDigestAt())
            .createdAt(saved.getCreatedAt())
            .build();
    }

    private Validated validate(SaveSavedSearchRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("A saved search needs a name and filters.");
        }
        String name = SourcingFields.trimToNull(request.getName());
        if (name == null) {
            throw new IllegalArgumentException("Give the saved search a name.");
        }
        if (name.length() > MAX_NAME) {
            throw new IllegalArgumentException(
                "Keep the saved search name under " + MAX_NAME + " characters.");
        }
        String query = lengthLimited(request.getQuery(), MAX_QUERY, "search words");
        String location = lengthLimited(request.getLocation(), MAX_LOCATION, "location");
        String provider = SourcingService.normalizeProvider(request.getProvider());
        String workMode = SourcingService.normalizeWorkMode(request.getWorkMode());
        BigDecimal minSalary = SourcingService.normalizeSalaryFloor(request.getMinSalary());
        String salaryCurrency = SourcingService.normalizeSalaryCurrency(
            request.getSalaryCurrency(), minSalary);
        Integer days = request.getPostedWithinDays();
        if (days != null && (days < 1 || days > 365)) {
            throw new IllegalArgumentException(
                "Choose a posting window between 1 and 365 days.");
        }
        return new Validated(name, query, provider, location, workMode, days,
            Boolean.TRUE.equals(request.getSalaryOnly()), minSalary, salaryCurrency);
    }

    private static String lengthLimited(String raw, int max, String label) {
        String value = SourcingFields.trimToNull(raw);
        if (value == null) {
            return null;
        }
        if (value.length() > max) {
            throw new IllegalArgumentException(
                "Keep the saved " + label + " under " + max + " characters.");
        }
        return value;
    }

    private String newToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private record Validated(String name,
                             String query,
                             String provider,
                             String location,
                             String workMode,
                             Integer postedWithinDays,
                             boolean salaryOnly,
                             BigDecimal minSalary,
                             String salaryCurrency) {
    }
}
