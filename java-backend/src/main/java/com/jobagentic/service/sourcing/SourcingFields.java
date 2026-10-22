package com.jobagentic.service.sourcing;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.web.util.HtmlUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Map;

/**
 * Small, shared readers for the three public board shapes.
 *
 * <p>All three providers return the same facts under different names, and all
 * three are inconsistent about which facts are present. These helpers keep the
 * "absent is not empty" distinction and make the date parsing identical across
 * boards, so a posting cannot be ordered differently just because it came from
 * Lever rather than Greenhouse.
 */
public final class SourcingFields {

    private static final Map<String, String> EMPLOYMENT_TYPES = Map.of(
        "fulltime", "Full-time",
        "full-time", "Full-time",
        "parttime", "Part-time",
        "part-time", "Part-time",
        "contract", "Contract",
        "intern", "Internship",
        "internship", "Internship",
        "temporary", "Temporary"
    );

    private SourcingFields() {
    }

    /** A string field, or "" when the provider omitted it. */
    public static String text(JsonNode node, String field) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return "";
        }
        return node.path(field).asText("");
    }

    public static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }

    public static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * An ISO offset timestamp, or a local one, in UTC.
     *
     * <p>Both engines store a {@code TIMESTAMP} without a zone, so an offset
     * from the provider is converted to UTC before it is written. A date that
     * cannot be parsed is absent, not today; pretending a posting is new
     * because its date was malformed would put it at the top of the feed.
     */
    public static LocalDateTime parseDate(String value) {
        String candidate = trimToNull(value);
        if (candidate == null) {
            return null;
        }
        try {
            return OffsetDateTime.parse(candidate)
                .withOffsetSameInstant(ZoneOffset.UTC)
                .toLocalDateTime()
                .truncatedTo(ChronoUnit.MICROS);
        } catch (DateTimeParseException ignored) {
            // Lever's epoch millis are handled separately; a bare local date is
            // the only other shape worth trying.
        }
        try {
            return LocalDateTime.parse(candidate).truncatedTo(ChronoUnit.MICROS);
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    public static LocalDateTime parseEpochMillis(long millis) {
        if (millis <= 0) {
            return null;
        }
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneOffset.UTC)
            .truncatedTo(ChronoUnit.MICROS);
    }

    /** The first department name in Greenhouse's array, or null. */
    public static String firstDepartment(JsonNode departments) {
        if (departments == null || !departments.isArray() || departments.isEmpty()) {
            return null;
        }
        return trimToNull(departments.get(0).path("name").asText(""));
    }

    /** A readable label for a provider's employment type, when it is known. */
    public static String employmentType(String raw) {
        String value = trimToNull(raw);
        if (value == null) {
            return null;
        }
        return EMPLOYMENT_TYPES.getOrDefault(value.toLowerCase(), value);
    }

    /**
     * Whether the posting is remote. The provider's explicit boolean wins; a
     * workplace label is the fallback. Null means the board did not say.
     */
    public static Boolean remote(String workplaceType, Boolean explicit) {
        if (explicit != null) {
            return explicit;
        }
        String value = trimToNull(workplaceType);
        if (value == null) {
            return null;
        }
        return "remote".equalsIgnoreCase(value);
    }

    /**
     * Greenhouse returns its HTML escaped a second time, so the text contains
     * {@code &lt;p&gt;} rather than {@code <p>}. Unescaping first and stripping
     * second is what makes the description readable and scorable; doing it the
     * other way leaves tags in the text the scorer then treats as words.
     */
    public static String plain(String html) {
        String value = trimToNull(html);
        if (value == null) {
            return "";
        }
        String unescaped = HtmlUtils.htmlUnescape(value);
        String withBreaks = unescaped
            .replaceAll("(?i)<br\\s*/?>", "\n")
            .replaceAll("(?i)</(p|div|li|h[1-6]|tr|section|article)>", "\n")
            .replaceAll("(?i)<li[^>]*>", "- ");
        String stripped = withBreaks.replaceAll("<[^>]+>", " ");
        String decoded = HtmlUtils.htmlUnescape(stripped);
        return decoded
            .replace('\u00a0', ' ')
            .replaceAll("[\\t\\x0B\\f\\r]+", " ")
            .replaceAll(" {2,}", " ")
            .replaceAll(" *\\n *", "\n")
            .replaceAll("\\n{3,}", "\n\n")
            .trim();
    }
}
