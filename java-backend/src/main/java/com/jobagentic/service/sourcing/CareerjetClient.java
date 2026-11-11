package com.jobagentic.service.sourcing;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Careerjet's public search API.
 *
 * <p>Careerjet is a search API. A configured entry is a saved search:
 * {@code careerjet:en_GB} uses the server defaults, while
 * {@code careerjet:en_GB:software-engineer:london} searches a specific role and
 * place. Careerjet returns a snippet rather than the full posting; that text is
 * stored exactly as returned, so the score is only as complete as the provider
 * made it.
 */
@Component
public class CareerjetClient implements BoardClient {

    private static final int PAGE_SIZE = 50;

    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String affidavit;
    private final String defaultLocale;
    private final String defaultKeywords;
    private final String defaultLocation;
    private final HttpClient http = HttpJson.client();

    public CareerjetClient(
            ObjectMapper objectMapper,
            @Value("${app.sourcing.careerjet-base-url:https://public.api.careerjet.net}") String baseUrl,
            @Value("${app.sourcing.careerjet-affid:}") String affidavit,
            @Value("${app.sourcing.careerjet-locale:en_GB}") String defaultLocale,
            @Value("${app.sourcing.careerjet-keywords:}") String defaultKeywords,
            @Value("${app.sourcing.careerjet-location:}") String defaultLocation) {
        this.objectMapper = objectMapper;
        this.baseUrl = trimTrailingSlash(baseUrl);
        this.affidavit = affidavit == null ? "" : affidavit.trim();
        this.defaultLocale = defaultLocale == null ? "" : defaultLocale.trim();
        this.defaultKeywords = defaultKeywords == null ? "" : defaultKeywords.trim();
        this.defaultLocation = defaultLocation == null ? "" : defaultLocation.trim();
    }

    @Override
    public String provider() {
        return "careerjet";
    }

    @Override
    public List<RawJob> fetch(Board board) {
        if (affidavit.isEmpty()) {
            throw new BoardFetchException(
                "Careerjet is not configured. Set SOURCING_CAREERJET_AFFID.");
        }

        String[] parts = board.token().split(":", -1);
        String locale = parts.length > 0 && !parts[0].isBlank() ? parts[0].trim() : defaultLocale;
        String keywords = parts.length > 1 ? humanize(parts[1]) : defaultKeywords;
        String location = parts.length > 2 ? humanize(parts[2]) : defaultLocation;
        if (keywords == null || keywords.isBlank()) {
            throw new BoardFetchException(
                "Careerjet board " + board.label() + " needs a search query or SOURCING_CAREERJET_KEYWORDS.");
        }

        StringBuilder url = new StringBuilder(baseUrl)
            .append("/search?locale_code=").append(encode(locale))
            .append("&keywords=").append(encode(keywords))
            .append("&affid=").append(encode(affidavit))
            .append("&pagesize=").append(PAGE_SIZE)
            .append("&page=1&sort=date");
        if (location != null && !location.isBlank()) {
            url.append("&location=").append(encode(location));
        }

        String body = HttpJson.get(http, URI.create(url.toString()));
        JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (JsonProcessingException e) {
            throw new BoardFetchException("Careerjet returned unreadable JSON for " + board.label() + ".", e);
        }

        JsonNode results = root.path("jobs");
        if (!results.isArray()) {
            throw new BoardFetchException("Careerjet returned no jobs array for " + board.label() + ".");
        }

        List<RawJob> jobs = new ArrayList<>();
        for (JsonNode job : results) {
            String jobUrl = SourcingFields.trimToNull(SourcingFields.text(job, "url"));
            String externalId = SourcingFields.stableId(jobUrl);
            String title = SourcingFields.trimToNull(SourcingFields.text(job, "title"));
            String description = SourcingFields.plain(SourcingFields.text(job, "description"));
            if (externalId == null || title == null || jobUrl == null || description.isEmpty()) {
                continue;
            }

            String company = SourcingFields.firstNonBlank(
                SourcingFields.text(job, "company"), board.company());
            String jobLocation = SourcingFields.firstNonBlank(
                SourcingFields.text(job, "locations"),
                SourcingFields.text(job, "location"));
            String employmentType = SourcingFields.employmentType(SourcingFields.text(job, "type"));
            Boolean remote = SourcingFields.remoteFromText(jobLocation);
            LocalDateTime postedAt = SourcingFields.parseDate(SourcingFields.text(job, "date"));

            jobs.add(new RawJob(
                externalId,
                company,
                title,
                jobLocation,
                jobUrl,
                description,
                null,
                employmentType,
                remote,
                postedAt
            ));
        }
        return jobs;
    }

    private static String humanize(String value) {
        String text = SourcingFields.trimToNull(value);
        return text == null ? null : text.replace('-', ' ').replace('_', ' ');
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String trimTrailingSlash(String value) {
        return value == null ? "" : value.replaceAll("/+$", "");
    }
}
