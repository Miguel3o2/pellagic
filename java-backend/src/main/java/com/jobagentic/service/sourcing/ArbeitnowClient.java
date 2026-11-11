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
 * Arbeitnow's public job-board API.
 *
 * <p>The feed returns a {@code data} array. Its {@code created_at} value is in
 * seconds, unlike Lever's milliseconds, so it is read with the matching helper.
 * Arbeitnow gives an explicit remote boolean; when it is absent, the location
 * text is the only fallback and an unknown location stays unknown.
 */
@Component
public class ArbeitnowClient implements BoardClient {

    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final HttpClient http = HttpJson.client();

    public ArbeitnowClient(
            ObjectMapper objectMapper,
            @Value("${app.sourcing.arbeitnow-base-url:https://www.arbeitnow.com}")
            String baseUrl) {
        this.objectMapper = objectMapper;
        this.baseUrl = trimTrailingSlash(baseUrl);
    }

    @Override
    public String provider() {
        return "arbeitnow";
    }

    @Override
    public List<RawJob> fetch(Board board) {
        String body = HttpJson.get(http, URI.create(baseUrl + "/api/job-board-api"));

        JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (JsonProcessingException e) {
            throw new BoardFetchException("Arbeitnow returned unreadable JSON for " + board.label() + ".", e);
        }

        JsonNode jobs = root.path("data");
        if (!jobs.isArray()) {
            throw new BoardFetchException("Arbeitnow returned no data array for " + board.label() + ".");
        }

        List<RawJob> result = new ArrayList<>();
        for (JsonNode job : jobs) {
            String externalId = SourcingFields.firstNonBlank(
                SourcingFields.text(job, "slug"),
                SourcingFields.stableId(SourcingFields.text(job, "url")));
            String title = SourcingFields.trimToNull(SourcingFields.text(job, "title"));
            String jobUrl = SourcingFields.trimToNull(SourcingFields.text(job, "url"));
            String description = SourcingFields.plain(SourcingFields.text(job, "description"));
            if (externalId == null || title == null || jobUrl == null || description.isEmpty()) {
                continue;
            }

            String company = SourcingFields.firstNonBlank(
                SourcingFields.text(job, "company_name"), board.company());
            String location = SourcingFields.trimToNull(SourcingFields.text(job, "location"));
            String department = SourcingFields.firstArrayText(job.path("tags"));
            String employmentType = SourcingFields.employmentTypeFromArray(job.path("job_types"));
            Boolean explicitRemote = job.has("remote") && !job.get("remote").isNull()
                ? job.get("remote").asBoolean()
                : null;
            Boolean remote = explicitRemote != null
                ? explicitRemote
                : SourcingFields.remoteFromText(location);
            LocalDateTime postedAt = SourcingFields.parseEpochSeconds(
                job.path("created_at").asLong(0));

            result.add(new RawJob(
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
        return result;
    }

    private static String trimTrailingSlash(String value) {
        return value == null ? "" : value.replaceAll("/+$", "");
    }
}
