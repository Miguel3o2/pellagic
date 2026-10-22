package com.jobagentic.service.sourcing;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Greenhouse's public job-board API.
 *
 * <p>It returns every posting with its description in one document, HTML
 * escaped. There is no pagination, so the response for a large employer is a
 * few megabytes; the HTTP layer's ceiling and the service's per-board cap are
 * what keep that bounded.
 */
@Component
public class GreenhouseClient implements BoardClient {

    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final HttpClient http = HttpJson.client();

    public GreenhouseClient(
            ObjectMapper objectMapper,
            @Value("${app.sourcing.greenhouse-base-url:https://boards-api.greenhouse.io}")
            String baseUrl) {
        this.objectMapper = objectMapper;
        this.baseUrl = trimTrailingSlash(baseUrl);
    }

    @Override
    public String provider() {
        return "greenhouse";
    }

    @Override
    public List<RawJob> fetch(Board board) {
        String url = baseUrl + "/v1/boards/" + board.token() + "/jobs?content=true";
        String body = HttpJson.get(http, URI.create(url));

        JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (JsonProcessingException e) {
            throw new BoardFetchException("Greenhouse returned unreadable JSON for " + board.label() + ".", e);
        }

        JsonNode jobs = root.path("jobs");
        if (!jobs.isArray()) {
            throw new BoardFetchException("Greenhouse returned no jobs array for " + board.label() + ".");
        }

        List<RawJob> result = new ArrayList<>();
        for (JsonNode job : jobs) {
            String externalId = SourcingFields.trimToNull(SourcingFields.text(job, "id"));
            String title = SourcingFields.trimToNull(SourcingFields.text(job, "title"));
            String jobUrl = SourcingFields.trimToNull(SourcingFields.text(job, "absolute_url"));
            String description = SourcingFields.plain(SourcingFields.text(job, "content"));
            if (externalId == null || title == null || jobUrl == null || description.isEmpty()) {
                continue;
            }

            String company = SourcingFields.firstNonBlank(
                SourcingFields.text(job, "company_name"), board.company());
            String location = SourcingFields.trimToNull(
                SourcingFields.text(job.path("location"), "name"));
            String department = SourcingFields.firstDepartment(job.path("departments"));
            LocalDateTime postedAt = SourcingFields.parseDate(SourcingFields.firstNonBlank(
                SourcingFields.text(job, "first_published"),
                SourcingFields.text(job, "updated_at")));

            result.add(new RawJob(
                externalId,
                company,
                title,
                location,
                jobUrl,
                description,
                department,
                null,
                null,
                postedAt
            ));
        }
        return result;
    }

    private static String trimTrailingSlash(String value) {
        return value == null ? "" : value.replaceAll("/+$", "");
    }
}
