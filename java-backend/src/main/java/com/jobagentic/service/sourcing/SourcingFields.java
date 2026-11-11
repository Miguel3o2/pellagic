package com.jobagentic.service.sourcing;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.web.util.HtmlUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Locale;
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

    private static final Map<String, String> EMPLOYMENT_TYPES = Map.ofEntries(
        Map.entry("fulltime", "Full-time"),
        Map.entry("full-time", "Full-time"),
        Map.entry("full_time", "Full-time"),
        Map.entry("full time", "Full-time"),
        Map.entry("parttime", "Part-time"),
        Map.entry("part-time", "Part-time"),
        Map.entry("part_time", "Part-time"),
        Map.entry("part time", "Part-time"),
        Map.entry("contract", "Contract"),
        Map.entry("contractor", "Contract"),
        Map.entry("intern", "Internship"),
        Map.entry("internship", "Internship"),
        Map.entry("temporary", "Temporary"),
        Map.entry("freelance", "Freelance"),
        Map.entry("permanent", "Permanent")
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
            // Careerjet and some feeds return a bare date. It is still a real
            // posted date, so keep it rather than dropping the ordering clue.
        }
        try {
            return LocalDate.parse(candidate).atStartOfDay();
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

    /** Arbeitnow's {@code created_at} is seconds, not milliseconds. */
    public static LocalDateTime parseEpochSeconds(long seconds) {
        if (seconds <= 0) {
            return null;
        }
        return LocalDateTime.ofInstant(Instant.ofEpochSecond(seconds), ZoneOffset.UTC)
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
        return EMPLOYMENT_TYPES.getOrDefault(value.toLowerCase(Locale.ROOT), value);
    }

    /**
     * A known employment type, or null when the value is just a tag.
     *
     * <p>Remote OK mixes tags such as "python" and "full-time" in one array.
     * This only accepts values the map recognises, so a skill tag can never
     * become an employment type.
     */
    public static String knownEmploymentType(String raw) {
        String value = trimToNull(raw);
        if (value == null) {
            return null;
        }
        return EMPLOYMENT_TYPES.get(value.toLowerCase(Locale.ROOT));
    }

    /** The first recognised employment type in a provider's tag array. */
    public static String employmentTypeFromArray(JsonNode array) {
        if (array == null || !array.isArray()) {
            return null;
        }
        for (JsonNode item : array) {
            String mapped = knownEmploymentType(item.asText(""));
            if (mapped != null) {
                return mapped;
            }
        }
        return null;
    }

    /** The first non-blank string in an array, or null. */
    public static String firstArrayText(JsonNode array) {
        if (array == null || !array.isArray() || array.isEmpty()) {
            return null;
        }
        for (JsonNode item : array) {
            String value = trimToNull(item.asText(""));
            if (value != null) {
                return value;
            }
        }
        return null;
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
     * Reads a remote signal from a free-text location such as "Remote (EU)",
     * "Worldwide" or "Hybrid - London". Unknown text stays null: the feed must
     * not guess a work mode it was not told.
     */
    public static Boolean remoteFromText(String value) {
        String text = trimToNull(value);
        if (text == null) {
            return null;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("remote") || lower.contains("anywhere") || lower.contains("worldwide")) {
            return true;
        }
        if (lower.contains("hybrid")) {
            return false;
        }
        if (lower.contains("on-site") || lower.contains("onsite") || lower.contains("on site")) {
            return false;
        }
        return null;
    }

    /**
     * A stable, bounded id for a provider that does not supply one. Careerjet
     * returns only a URL; a 64-character SHA-256 keeps the unique key honest
     * without storing a URL that can exceed the id column.
     */
    public static String stableId(String value) {
        String text = trimToNull(value);
        if (text == null) {
            return null;
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required but not available.", e);
        }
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
