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
 * Ashby's public job-board API.
 *
 * <p>Ashby returns an object with a {@code jobs} array and marks some entries
 * as unlisted. Unlisted postings are deliberately skipped: they are not part of
 * the public board a candidate would see, even though the API will hand them
 * over.
 */
@Component
public class AshbyClient implements BoardClient {

    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final HttpClient http = HttpJson.client();

    public AshbyClient(
            ObjectMapper objectMapper,
            @Value("${app.sourcing.ashby-base-url:https://api.ashbyhq.com}")
            String baseUrl) {
        this.objectMapper = objectMapper;
        this.baseUrl = trimTrailingSlash(baseUrl);
    }

    @Override
    public String provider() {
        return "ashby";
    }

    @Override
    public List<RawJob> fetch(Board board) {
        String url = baseUrl + "/posting-api/job-board/" + board.token()
            + "?includeCompensation=true";
        String body = HttpJson.get(http, URI.create(url));

        JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (JsonProcessingException e) {
            throw new BoardFetchException("Ashby returned unreadable JSON for " + board.label() + ".", e);
        }

        JsonNode jobs = root.path("jobs");
        if (!jobs.isArray()) {
            throw new BoardFetchException("Ashby returned no jobs array for " + board.label() + ".");
        }

        List<RawJob> result = new ArrayList<>();
        for (JsonNode job : jobs) {
            if (job.has("isListed") && !job.get("isListed").asBoolean(true)) {
                continue;
            }

            String externalId = SourcingFields.trimToNull(SourcingFields.text(job, "id"));
            String title = SourcingFields.trimToNull(SourcingFields.text(job, "title"));
            String jobUrl = SourcingFields.trimToNull(SourcingFields.text(job, "jobUrl"));
            String description = SourcingFields.firstNonBlank(
                SourcingFields.text(job, "descriptionPlain"),
                SourcingFields.plain(SourcingFields.text(job, "descriptionHtml")));
            if (externalId == null || title == null || jobUrl == null || description == null) {
                continue;
            }

            String location = SourcingFields.trimToNull(SourcingFields.text(job, "location"));
            String department = SourcingFields.firstNonBlank(
                SourcingFields.text(job, "department"),
                SourcingFields.text(job, "team"));
            String employmentType = SourcingFields.employmentType(
                SourcingFields.text(job, "employmentType"));

            Boolean explicitRemote = job.has("isRemote") && !job.get("isRemote").isNull()
                ? job.get("isRemote").asBoolean()
                : null;
            Boolean remote = SourcingFields.remote(
                SourcingFields.text(job, "workplaceType"), explicitRemote);

            LocalDateTime postedAt = SourcingFields.parseDate(SourcingFields.text(job, "publishedAt"));

            // Ashby only includes compensation when asked. The salary component
            // is the one to use; equity is not annual pay and is never treated
            // as such. The summary is kept for display because it may name
            // equity alongside the range.
            JsonNode compensation = job.path("compensation");
            JsonNode salaryComponent = null;
            for (JsonNode component : compensation.path("summaryComponents")) {
                if ("Salary".equalsIgnoreCase(
                        SourcingFields.text(component, "compensationType"))) {
                    salaryComponent = component;
                    break;
                }
            }
            String salaryText = SourcingFields.firstNonBlank(
                SourcingFields.text(compensation, "scrapeableCompensationSalarySummary"),
                SourcingFields.text(compensation, "compensationTierSummary"));
            BigDecimal salaryMin = SourcingFields.money(salaryComponent, "minValue");
            BigDecimal salaryMax = SourcingFields.money(salaryComponent, "maxValue");
            String salaryCurrency = SourcingFields.currencyCode(
                SourcingFields.text(salaryComponent, "currencyCode"));
            String salaryPeriod = SourcingFields.salaryPeriod(
                SourcingFields.text(salaryComponent, "interval"));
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
