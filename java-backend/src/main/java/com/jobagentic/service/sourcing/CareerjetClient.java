package com.jobagentic.service.sourcing;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Careerjet's v4 publisher search API.
 *
 * <p>v4 is not the legacy {@code /search?affid=...} endpoint. It authenticates
 * with HTTP Basic (the API key is the username, the password is empty), and the
 * publisher account authorises the caller by IP as well as by key. It also
 * requires the end user's IP and user agent, plus a Referer naming the
 * registered publisher page. Those are configuration, not guesses: a missing
 * value fails the board with a message naming the setting, rather than sending
 * a request Careerjet will reject.
 *
 * <p>A configured entry is a saved search:
 * {@code careerjet:en_GB:software-engineer:london}.
 */
@Component
public class CareerjetClient implements BoardClient {

    private static final int PAGE_SIZE = 50;

    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String apiKey;
    private final String userIp;
    private final String userAgent;
    private final String referer;
    private final String defaultLocale;
    private final String defaultKeywords;
    private final String defaultLocation;
    private final HttpClient http = HttpJson.client();

    public CareerjetClient(
            ObjectMapper objectMapper,
            @Value("${app.sourcing.careerjet-base-url:https://search.api.careerjet.net}") String baseUrl,
            @Value("${app.sourcing.careerjet-api-key:}") String apiKey,
            @Value("${app.sourcing.careerjet-user-ip:}") String userIp,
            @Value("${app.sourcing.careerjet-user-agent:Pelagic/1.0 (+https://pelagic.app)}") String userAgent,
            @Value("${app.sourcing.careerjet-referer:}") String referer,
            @Value("${app.sourcing.careerjet-locale:en_GB}") String defaultLocale,
            @Value("${app.sourcing.careerjet-keywords:}") String defaultKeywords,
            @Value("${app.sourcing.careerjet-location:}") String defaultLocation) {
        this.objectMapper = objectMapper;
        this.baseUrl = trimTrailingSlash(baseUrl);
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.userIp = userIp == null ? "" : userIp.trim();
        this.userAgent = userAgent == null || userAgent.isBlank()
            ? "Pelagic/1.0"
            : userAgent.trim();
        this.referer = referer == null ? "" : referer.trim();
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
        requireConfigured();

        String[] parts = board.token().split(":", -1);
        String locale = parts.length > 0 && !parts[0].isBlank() ? parts[0].trim() : defaultLocale;
        String keywords = parts.length > 1 ? humanize(parts[1]) : defaultKeywords;
        String location = parts.length > 2 ? humanize(parts[2]) : defaultLocation;
        if (keywords == null || keywords.isBlank()) {
            throw new BoardFetchException(
                "Careerjet board " + board.label() + " needs a search query or SOURCING_CAREERJET_KEYWORDS.");
        }

        StringBuilder url = new StringBuilder(baseUrl)
            .append("/v4/query?locale_code=").append(encode(locale))
            .append("&keywords=").append(encode(keywords))
            .append("&pagesize=").append(PAGE_SIZE)
            .append("&page=1&sort=date")
            .append("&user_ip=").append(encode(userIp))
            .append("&user_agent=").append(encode(userAgent));
        if (location != null && !location.isBlank()) {
            url.append("&location=").append(encode(location));
        }

        String body = HttpJson.get(http, URI.create(url.toString()), headers());
        JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (JsonProcessingException e) {
            throw new BoardFetchException("Careerjet returned unreadable JSON for " + board.label() + ".", e);
        }

        String type = root.path("type").asText("");
        if ("LOCATIONS".equals(type)) {
            String message = root.path("message").asText("the location did not resolve");
            throw new BoardFetchException("Careerjet could not resolve the location for "
                + board.label() + ": " + message + ".");
        }

        JsonNode results = root.path("jobs");
        if (!results.isArray()) {
            throw new BoardFetchException("Careerjet returned no jobs array for " + board.label() + ".");
        }

        List<RawJob> jobs = new ArrayList<>();
        for (JsonNode job : results) {
            String jobUrl = SourcingFields.trimToNull(SourcingFields.text(job, "url"));
            String externalId = SourcingFields.firstNonBlank(
                SourcingFields.text(job, "id"),
                SourcingFields.stableId(jobUrl));
            String title = SourcingFields.trimToNull(SourcingFields.text(job, "title"));
            String description = SourcingFields.plain(SourcingFields.firstNonBlank(
                SourcingFields.text(job, "description"),
                SourcingFields.text(job, "snippet")));
            if (externalId == null || title == null || jobUrl == null || description.isEmpty()) {
                continue;
            }

            String company = SourcingFields.firstNonBlank(
                SourcingFields.text(job, "company"), board.company());
            String jobLocation = SourcingFields.firstNonBlank(
                SourcingFields.text(job, "locations"),
                SourcingFields.firstArrayText(job.path("locations")),
                SourcingFields.text(job, "location"));
            String employmentType = SourcingFields.employmentType(SourcingFields.text(job, "type"));
            Boolean remote = SourcingFields.remoteFromText(jobLocation);
            LocalDateTime postedAt = SourcingFields.parseDate(SourcingFields.text(job, "date"));

            // v4 returns both a display sentence and parsed amounts. Prefer the
            // parsed fields; fall back to the sentence only for whatever is
            // missing, so a malformed amount cannot invent a range.
            String salaryText = SourcingFields.trimToNull(SourcingFields.text(job, "salary"));
            BigDecimal salaryMin = SourcingFields.money(job, "salary_min");
            BigDecimal salaryMax = SourcingFields.money(job, "salary_max");
            String salaryCurrency = SourcingFields.currencyCode(
                SourcingFields.text(job, "salary_currency_code"));
            String salaryPeriod = SourcingFields.salaryPeriod(
                SourcingFields.text(job, "salary_type"));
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
                salaryMin,
                salaryMax,
                salaryCurrency,
                salaryPeriod
            ));
        }
        return jobs;
    }

    private void requireConfigured() {
        if (apiKey.isEmpty()) {
            throw new BoardFetchException(
                "Careerjet is not configured. Set SOURCING_CAREERJET_API_KEY.");
        }
        if (userIp.isEmpty()) {
            throw new BoardFetchException(
                "Careerjet needs SOURCING_CAREERJET_USER_IP: it authorises calls by IP, "
                    + "so the server's egress IP must be allowlisted in the publisher account.");
        }
        if (referer.isEmpty()) {
            throw new BoardFetchException(
                "Careerjet needs SOURCING_CAREERJET_REFERER: set it to the publisher page "
                    + "registered with Careerjet.");
        }
    }

    private Map<String, String> headers() {
        String credentials = Base64.getEncoder()
            .encodeToString((apiKey + ":").getBytes(StandardCharsets.UTF_8));
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Basic " + credentials);
        headers.put("Referer", referer);
        headers.put("User-Agent", userAgent);
        return headers;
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
