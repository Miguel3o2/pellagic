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
 * Remote OK's public job feed.
 *
 * <p>The response is an array whose first entry is a legal notice rather than a
 * posting. Entries without a position, URL or description are skipped for the
 * same reason the ATS clients skip them: a role the scorer cannot read is not
 * a role worth putting in front of a person.
 *
 * <p>Remote OK is a remote-only board, so every posting is marked remote. That
 * is the provider's own definition, not a guess from the text.
 */
@Component
public class RemoteOkClient implements BoardClient {

    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final HttpClient http = HttpJson.client();

    public RemoteOkClient(
            ObjectMapper objectMapper,
            @Value("${app.sourcing.remoteok-base-url:https://remoteok.com}")
            String baseUrl) {
        this.objectMapper = objectMapper;
        this.baseUrl = trimTrailingSlash(baseUrl);
    }

    @Override
    public String provider() {
        return "remoteok";
    }

    @Override
    public List<RawJob> fetch(Board board) {
        String body = HttpJson.get(http, URI.create(baseUrl + "/api"));

        JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (JsonProcessingException e) {
            throw new BoardFetchException("Remote OK returned unreadable JSON for " + board.label() + ".", e);
        }
        if (!root.isArray()) {
            throw new BoardFetchException("Remote OK returned no jobs array for " + board.label() + ".");
        }

        List<RawJob> result = new ArrayList<>();
        for (JsonNode job : root) {
            String externalId = SourcingFields.trimToNull(SourcingFields.text(job, "id"));
            String title = SourcingFields.trimToNull(SourcingFields.text(job, "position"));
            String jobUrl = SourcingFields.firstNonBlank(
                SourcingFields.text(job, "url"),
                SourcingFields.text(job, "apply_url"));
            String description = SourcingFields.plain(SourcingFields.text(job, "description"));
            if (externalId == null || title == null || jobUrl == null || description.isEmpty()) {
                continue;
            }

            String company = SourcingFields.firstNonBlank(
                SourcingFields.text(job, "company"), board.company());
            String location = SourcingFields.trimToNull(SourcingFields.text(job, "location"));
            String department = SourcingFields.firstArrayText(job.path("tags"));
            String employmentType = SourcingFields.employmentTypeFromArray(job.path("tags"));
            LocalDateTime postedAt = SourcingFields.parseDate(SourcingFields.text(job, "date"));

            result.add(new RawJob(
                externalId,
                company,
                title,
                location,
                jobUrl,
                description,
                department,
                employmentType,
                Boolean.TRUE,
                postedAt
            ));
        }
        return result;
    }

    private static String trimTrailingSlash(String value) {
        return value == null ? "" : value.replaceAll("/+$", "");
    }
}
