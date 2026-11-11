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
 * Adzuna's licensed job-search API.
 *
 * <p>Adzuna is a search API, not a board. A configured entry is a saved search:
 * {@code adzuna:gb} uses the server's default query, while
 * {@code adzuna:gb:software-engineer:london} searches a specific role and
 * place. Hyphens stand in for spaces because the board token is a config key.
 *
 * <p>No request is made when the app id or key is absent. The refresh reports
 * the board as failed and leaves the other providers alone.
 */
@Component
public class AdzunaClient implements BoardClient {

    private static final int PAGE_SIZE = 50;

    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String appId;
    private final String appKey;
    private final String defaultWhat;
    private final String defaultWhere;
    private final HttpClient http = HttpJson.client();

    public AdzunaClient(
            ObjectMapper objectMapper,
            @Value("${app.sourcing.adzuna-base-url:https://api.adzuna.com}") String baseUrl,
            @Value("${app.sourcing.adzuna-app-id:}") String appId,
            @Value("${app.sourcing.adzuna-app-key:}") String appKey,
            @Value("${app.sourcing.adzuna-what:}") String defaultWhat,
            @Value("${app.sourcing.adzuna-where:}") String defaultWhere) {
        this.objectMapper = objectMapper;
        this.baseUrl = trimTrailingSlash(baseUrl);
        this.appId = appId == null ? "" : appId.trim();
        this.appKey = appKey == null ? "" : appKey.trim();
        this.defaultWhat = defaultWhat == null ? "" : defaultWhat.trim();
        this.defaultWhere = defaultWhere == null ? "" : defaultWhere.trim();
    }

    @Override
    public String provider() {
        return "adzuna";
    }

    @Override
    public List<RawJob> fetch(Board board) {
        if (appId.isEmpty() || appKey.isEmpty()) {
            throw new BoardFetchException(
                "Adzuna is not configured. Set SOURCING_ADZUNA_APP_ID and SOURCING_ADZUNA_APP_KEY.");
        }

        String[] parts = board.token().split(":", -1);
        String country = parts.length > 0 ? parts[0].trim() : "";
        if (country.isEmpty()) {
            throw new BoardFetchException("Adzuna board " + board.label() + " needs a country code.");
        }
        String what = parts.length > 1 ? humanize(parts[1]) : defaultWhat;
        String where = parts.length > 2 ? humanize(parts[2]) : defaultWhere;
        if (what == null || what.isBlank()) {
            throw new BoardFetchException(
                "Adzuna board " + board.label() + " needs a search query or SOURCING_ADZUNA_WHAT.");
        }

        StringBuilder url = new StringBuilder(baseUrl)
            .append("/v1/api/jobs/").append(encode(country))
            .append("/search/1?app_id=").append(encode(appId))
            .append("&app_key=").append(encode(appKey))
            .append("&results_per_page=").append(PAGE_SIZE)
            .append("&what=").append(encode(what));
        if (where != null && !where.isBlank()) {
            url.append("&where=").append(encode(where));
        }

        String body = HttpJson.get(http, URI.create(url.toString()));
        JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (JsonProcessingException e) {
            throw new BoardFetchException("Adzuna returned unreadable JSON for " + board.label() + ".", e);
        }

        JsonNode results = root.path("results");
        if (!results.isArray()) {
            throw new BoardFetchException("Adzuna returned no results array for " + board.label() + ".");
        }

        List<RawJob> jobs = new ArrayList<>();
        for (JsonNode job : results) {
            String externalId = SourcingFields.trimToNull(SourcingFields.text(job, "id"));
            String title = SourcingFields.trimToNull(SourcingFields.text(job, "title"));
            String jobUrl = SourcingFields.trimToNull(SourcingFields.text(job, "redirect_url"));
            String description = SourcingFields.plain(SourcingFields.text(job, "description"));
            if (externalId == null || title == null || jobUrl == null || description.isEmpty()) {
                continue;
            }

            String company = SourcingFields.firstNonBlank(
                SourcingFields.text(job.path("company"), "display_name"), board.company());
            String location = SourcingFields.trimToNull(
                SourcingFields.text(job.path("location"), "display_name"));
            String department = SourcingFields.trimToNull(
                SourcingFields.text(job.path("category"), "label"));
            String employmentType = SourcingFields.employmentType(
                SourcingFields.text(job, "contract_time"));
            Boolean remote = SourcingFields.remoteFromText(location);
            LocalDateTime postedAt = SourcingFields.parseDate(SourcingFields.text(job, "created"));

            jobs.add(new RawJob(
                externalId,
                company,
                title,
                location,
                jobUrl,
                description,
                department,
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
