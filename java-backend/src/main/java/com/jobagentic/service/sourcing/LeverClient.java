package com.jobagentic.service.sourcing;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Lever's public postings API.
 *
 * <p>Lever returns an array rather than an object and gives a plain-text
 * description alongside the HTML one. The plain text is preferred: it is
 * already what the scorer should see, and stripping HTML that has a plain
 * sibling would only introduce a chance to lose a line break.
 */
@Component
public class LeverClient implements BoardClient {

    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final HttpClient http = HttpJson.client();

    public LeverClient(
            ObjectMapper objectMapper,
            @Value("${app.sourcing.lever-base-url:https://api.lever.co}")
            String baseUrl) {
        this.objectMapper = objectMapper;
        this.baseUrl = trimTrailingSlash(baseUrl);
    }

    @Override
    public String provider() {
        return "lever";
    }

    @Override
    public List<RawJob> fetch(Board board) {
        String url = baseUrl + "/v0/postings/" + board.token() + "?mode=json";
        String body = HttpJson.get(http, URI.create(url));

        JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (JsonProcessingException e) {
            throw new BoardFetchException("Lever returned unreadable JSON for " + board.label() + ".", e);
        }
        if (!root.isArray()) {
            throw new BoardFetchException("Lever returned no postings array for " + board.label() + ".");
        }

        List<RawJob> result = new ArrayList<>();
        for (JsonNode job : root) {
            String externalId = SourcingFields.trimToNull(SourcingFields.text(job, "id"));
            String title = SourcingFields.trimToNull(SourcingFields.text(job, "text"));
            String jobUrl = SourcingFields.trimToNull(SourcingFields.text(job, "hostedUrl"));
            String description = SourcingFields.firstNonBlank(
                SourcingFields.text(job, "descriptionPlain"),
                SourcingFields.plain(SourcingFields.text(job, "description")));
            if (externalId == null || title == null || jobUrl == null || description == null) {
                continue;
            }

            JsonNode categories = job.path("categories");
            String location = SourcingFields.trimToNull(SourcingFields.text(categories, "location"));
            String department = SourcingFields.firstNonBlank(
                SourcingFields.text(categories, "department"),
                SourcingFields.text(categories, "team"));
            String employmentType = SourcingFields.employmentType(
                SourcingFields.text(categories, "commitment"));

            LocalDateTime postedAt = SourcingFields.parseEpochMillis(job.path("createdAt").asLong(0));
            Boolean remote = SourcingFields.remote(
                SourcingFields.text(job, "workplaceType"), null);

            // Lever publishes a real salaryRange when the employer fills one in.
            // The interval decides whether the numbers can be annualised; a
            // one-time bonus is not a salary and is left out of the filter.
            JsonNode range = job.path("salaryRange");
            String salaryText = SourcingFields.trimToNull(
                SourcingFields.text(job, "salaryDescriptionPlain"));
            BigDecimal salaryMin = SourcingFields.money(range, "min");
            BigDecimal salaryMax = SourcingFields.money(range, "max");
            String salaryCurrency = SourcingFields.currencyCode(
                SourcingFields.text(range, "currency"));
            String salaryPeriod = SourcingFields.salaryPeriod(
                SourcingFields.text(range, "interval"));
            if (salaryMin == null && salaryMax == null) {
                SourcingFields.Salary parsed = SourcingFields.parseSalaryText(salaryText);
                salaryMin = parsed.min();
                salaryMax = parsed.max();
                if (salaryCurrency == null) {
                    salaryCurrency = parsed.currency();
                }
                if (salaryPeriod == null) {
                    salaryPeriod = parsed.period();
                }
            }
            if (salaryCurrency == null || salaryPeriod == null) {
                salaryMin = null;
                salaryMax = null;
            }

            result.add(new RawJob(
                externalId,
                board.company(),
                title,
                location,
                jobUrl,
                description,
                department,
                employmentType,
                remote,
                postedAt,
                salaryText,
                salaryMin,
                salaryMax,
                salaryCurrency,
                salaryPeriod
            ));
        }
        return result;
    }

    private static String trimTrailingSlash(String value) {
        return value == null ? "" : value.replaceAll("/+$", "");
    }
}
