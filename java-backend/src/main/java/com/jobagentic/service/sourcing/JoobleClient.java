package com.jobagentic.service.sourcing;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Jooble's licensed search API.
 *
 * <p>Jooble takes a JSON body rather than query parameters. A configured entry
 * is a saved search: {@code jooble:software-engineer:london}. The provider
 * returns a snippet, not the full posting; the text is stored as returned so a
 * score is never based on words the provider did not supply.
 */
@Component
public class JoobleClient implements BoardClient {

    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String apiKey;
    private final String defaultLocation;
    private final HttpClient http = HttpJson.client();

    public JoobleClient(
            ObjectMapper objectMapper,
            @Value("${app.sourcing.jooble-base-url:https://jooble.org/api}") String baseUrl,
            @Value("${app.sourcing.jooble-api-key:}") String apiKey,
            @Value("${app.sourcing.jooble-location:}") String defaultLocation) {
        this.objectMapper = objectMapper;
        this.baseUrl = trimTrailingSlash(baseUrl);
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.defaultLocation = defaultLocation == null ? "" : defaultLocation.trim();
    }

    @Override
    public String provider() {
        return "jooble";
    }

    @Override
    public List<RawJob> fetch(Board board) {
        if (apiKey.isEmpty()) {
            throw new BoardFetchException(
                "Jooble is not configured. Set SOURCING_JOOBLE_API_KEY.");
        }

        String[] parts = board.token().split(":", -1);
        String keywords = parts.length > 0 ? humanize(parts[0]) : null;
        String location = parts.length > 1 ? humanize(parts[1]) : defaultLocation;
        if (keywords == null || keywords.isBlank()) {
            throw new BoardFetchException(
                "Jooble board " + board.label() + " needs a search query.");
        }

        ObjectNode request = objectMapper.createObjectNode();
        request.put("keywords", keywords);
        request.put("page", "1");
        if (location != null && !location.isBlank()) {
            request.put("location", location);
        }

        String json;
        try {
            json = objectMapper.writeValueAsString(request);
        } catch (JsonProcessingException e) {
            throw new BoardFetchException("Could not build the Jooble request for " + board.label() + ".", e);
        }

        String body = HttpJson.postJson(http, URI.create(baseUrl + "/" + apiKey), json);
        JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (JsonProcessingException e) {
            throw new BoardFetchException("Jooble returned unreadable JSON for " + board.label() + ".", e);
        }

        JsonNode results = root.path("jobs");
        if (!results.isArray()) {
            throw new BoardFetchException("Jooble returned no jobs array for " + board.label() + ".");
        }

        List<RawJob> jobs = new ArrayList<>();
        for (JsonNode job : results) {
            String jobUrl = SourcingFields.trimToNull(SourcingFields.text(job, "link"));
            String externalId = SourcingFields.firstNonBlank(
                SourcingFields.text(job, "id"),
                SourcingFields.stableId(jobUrl));
            String title = SourcingFields.trimToNull(SourcingFields.text(job, "title"));
            String description = SourcingFields.plain(SourcingFields.text(job, "snippet"));
            if (externalId == null || title == null || jobUrl == null || description.isEmpty()) {
                continue;
            }

            String company = SourcingFields.firstNonBlank(
                SourcingFields.text(job, "company"), board.company());
            String jobLocation = SourcingFields.trimToNull(SourcingFields.text(job, "location"));
            String employmentType = SourcingFields.employmentType(SourcingFields.text(job, "type"));
            Boolean remote = SourcingFields.remoteFromText(jobLocation);
            LocalDateTime postedAt = SourcingFields.parseDate(SourcingFields.text(job, "updated"));

            String salaryText = SourcingFields.trimToNull(SourcingFields.text(job, "salary"));
            SourcingFields.Salary salary = SourcingFields.parseSalaryText(salaryText);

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
                postedAt,
                salaryText,
                salary.min(),
                salary.max(),
                salary.currency(),
                salary.period()
            ));
        }
        return jobs;
    }

    private static String humanize(String value) {
        String text = SourcingFields.trimToNull(value);
        return text == null ? null : text.replace('-', ' ').replace('_', ' ');
    }

    private static String trimTrailingSlash(String value) {
        return value == null ? "" : value.replaceAll("/+$", "");
    }
}
