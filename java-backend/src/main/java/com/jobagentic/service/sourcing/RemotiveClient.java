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
 * Remotive's public remote-job feed.
 *
 * <p>Remotive returns one object with a {@code jobs} array. Every role on the
 * board is remote, and the location field describes where the employer will
 * hire from rather than an office. The description is HTML; it is converted to
 * plain text before it reaches the scorer.
 */
@Component
public class RemotiveClient implements BoardClient {

    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final HttpClient http = HttpJson.client();

    public RemotiveClient(
            ObjectMapper objectMapper,
            @Value("${app.sourcing.remotive-base-url:https://remotive.com}")
            String baseUrl) {
        this.objectMapper = objectMapper;
        this.baseUrl = trimTrailingSlash(baseUrl);
    }

    @Override
    public String provider() {
        return "remotive";
    }

    @Override
    public List<RawJob> fetch(Board board) {
        String body = HttpJson.get(http, URI.create(baseUrl + "/api/remote-jobs"));

        JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (JsonProcessingException e) {
            throw new BoardFetchException("Remotive returned unreadable JSON for " + board.label() + ".", e);
        }

        JsonNode jobs = root.path("jobs");
        if (!jobs.isArray()) {
            throw new BoardFetchException("Remotive returned no jobs array for " + board.label() + ".");
        }

        List<RawJob> result = new ArrayList<>();
        for (JsonNode job : jobs) {
            String externalId = SourcingFields.trimToNull(SourcingFields.text(job, "id"));
            String title = SourcingFields.trimToNull(SourcingFields.text(job, "title"));
            String jobUrl = SourcingFields.trimToNull(SourcingFields.text(job, "url"));
            String description = SourcingFields.plain(SourcingFields.text(job, "description"));
            if (externalId == null || title == null || jobUrl == null || description.isEmpty()) {
                continue;
            }

            String company = SourcingFields.firstNonBlank(
                SourcingFields.text(job, "company_name"), board.company());
            String location = SourcingFields.trimToNull(
                SourcingFields.text(job, "candidate_required_location"));
            String department = SourcingFields.trimToNull(SourcingFields.text(job, "category"));
            String employmentType = SourcingFields.employmentType(
                SourcingFields.text(job, "job_type"));
            LocalDateTime postedAt = SourcingFields.parseDate(
                SourcingFields.text(job, "publication_date"));

            // Remotive's salary is a sentence, often without a period ("$35,3k-
            // $52k"). It is shown as written; the numbers only become filterable
            // when the sentence names both a currency and a pay period.
            String salaryText = SourcingFields.trimToNull(SourcingFields.text(job, "salary"));
            SourcingFields.Salary salary = SourcingFields.parseSalaryText(salaryText);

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
                postedAt,
                salaryText,
                salary.min(),
                salary.max(),
                salary.currency(),
                salary.period()
            ));
        }
        return result;
    }

    private static String trimTrailingSlash(String value) {
        return value == null ? "" : value.replaceAll("/+$", "");
    }
}
