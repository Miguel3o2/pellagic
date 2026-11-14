package com.jobagentic.service.sourcing;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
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
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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

    /**
     * A number in a salary sentence: grouped thousands ("45,000", "1.234.567",
     * "1 234 567"), a plain amount ("120000"), a decimal ("35,3") and an
     * optional k suffix. The optional k is what turns "£45k" into 45,000.
     */
    private static final Pattern SALARY_AMOUNT = Pattern.compile(
        "(\\d{1,3}(?:[ \\u00a0.,]\\d{3})+(?:[.,]\\d+)?|\\d+(?:[.,]\\d+)?)\\s*([kK])?");

    private static final Pattern SALARY_CURRENCY_CODE = Pattern.compile(
        "\\b(GBP|USD|EUR|CAD|AUD|NZD|INR|SGD|CHF|ZAR|AED|SAR|QAR|JPY|PLN|BRL|MXN|"
            + "SEK|NOK|DKK|CZK|HUF|RON|TRY|ILS|EGP|HKD|KRW)\\b",
        Pattern.CASE_INSENSITIVE);

    /**
     * The words before the first amount decide whether a single number is a
     * ceiling or a floor. A currency symbol may sit between the qualifier and
     * the number ("Up to £60,000"), so it is allowed before the end anchor.
     */
    private static final Pattern SALARY_UP_TO = Pattern.compile(
        "(?s).*\\b(up to|maximum|max\\.?|no more than|not exceeding)"
            + "\\s*[£€$₹]?\\s*$");
    private static final Pattern SALARY_FROM = Pattern.compile(
        "(?s).*\\b(from|starting at|minimum|min\\.?|at least)"
            + "\\s*[£€$₹]?\\s*$");

    /** A sanity ceiling: a salary field is not a budget or a share count. */
    private static final BigDecimal MAX_MONEY = new BigDecimal("100000000");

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
     * A provider's own salary wording, kept verbatim. The feed shows this
     * sentence rather than inventing a "typical" range, and the numeric fields
     * below are only filled when the wording can be read without guessing.
     */
    public record Salary(String text,
                         BigDecimal min,
                         BigDecimal max,
                         String currency,
                         String period) {
    }

    /**
     * Reads a salary sentence such as "£45,000 - £55,000 per year" or
     * "USD 120,000 annually".
     *
     * <p>The parse is deliberately narrow. A currency is only taken from an
     * explicit code or an unambiguous symbol, so a bare "$" is left unknown
     * rather than assumed to be USD. A pay period is only taken from explicit
     * wording, so a range without "per year" is never annualised. When either
     * is missing the text is still returned for display, but the numbers are
     * not offered to the salary filter.
     */
    public static Salary parseSalaryText(String raw) {
        String text = trimToNull(raw);
        if (text == null) {
            return new Salary(null, null, null, null, null);
        }
        String currency = salaryCurrency(text);
        String period = salaryPeriod(text);

        Matcher matcher = SALARY_AMOUNT.matcher(text);
        List<BigDecimal> amounts = new ArrayList<>(2);
        int firstStart = -1;
        while (matcher.find() && amounts.size() < 2) {
            BigDecimal amount = parseAmount(matcher.group(1), matcher.group(2));
            if (amount == null) {
                continue;
            }
            if (amounts.isEmpty()) {
                firstStart = matcher.start();
            }
            amounts.add(amount);
        }

        if (amounts.isEmpty()) {
            return new Salary(text, null, null, currency, period);
        }

        BigDecimal min;
        BigDecimal max;
        if (amounts.size() == 1) {
            String before = text.substring(0, Math.max(0, firstStart)).toLowerCase(Locale.ROOT);
            if (SALARY_UP_TO.matcher(before).matches()) {
                min = null;
                max = amounts.get(0);
            } else if (SALARY_FROM.matcher(before).matches()) {
                min = amounts.get(0);
                max = null;
            } else {
                min = amounts.get(0);
                max = amounts.get(0);
            }
        } else {
            min = amounts.get(0).min(amounts.get(1));
            max = amounts.get(0).max(amounts.get(1));
        }
        return new Salary(text, min, max, currency, period);
    }

    /** A numeric salary field, or null when it is absent, zero or not money. */
    public static BigDecimal money(JsonNode node, String field) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) {
            return null;
        }
        if (value.isNumber()) {
            return positive(value.decimalValue());
        }
        return positive(parseAmount(value.asText(""), null));
    }

    /** An ISO 4217 code from a provider field, or null when it is not one. */
    public static String currencyCode(String raw) {
        String value = trimToNull(raw);
        if (value == null) {
            return null;
        }
        String upper = value.toUpperCase(Locale.ROOT);
        return upper.matches("[A-Z]{3}") ? upper : null;
    }

    /**
     * The currency a salary sentence names. "$" alone is ambiguous (USD, CAD,
     * AUD and others all use it), so it is only accepted when a country prefix
     * or an explicit code disambiguates it.
     */
    public static String salaryCurrency(String raw) {
        String text = trimToNull(raw);
        if (text == null) {
            return null;
        }
        String upper = text.toUpperCase(Locale.ROOT);
        if (upper.contains("US$")) {
            return "USD";
        }
        if (upper.contains("C$")) {
            return "CAD";
        }
        if (upper.contains("A$")) {
            return "AUD";
        }
        if (upper.contains("S$")) {
            return "SGD";
        }
        if (upper.contains("R$")) {
            return "BRL";
        }
        Matcher code = SALARY_CURRENCY_CODE.matcher(text);
        if (code.find()) {
            return code.group(1).toUpperCase(Locale.ROOT);
        }
        if (text.indexOf('£') >= 0) {
            return "GBP";
        }
        if (text.indexOf('€') >= 0) {
            return "EUR";
        }
        if (text.indexOf('₹') >= 0) {
            return "INR";
        }
        // "¥" is used by both JPY and CNY; leave it unresolved.
        return null;
    }

    /**
     * The pay period a salary sentence or provider interval names, as YEAR,
     * MONTH, WEEK, DAY or HOUR. Unknown wording stays null, which keeps the
     * amount out of annual comparisons.
     */
    public static String salaryPeriod(String raw) {
        String value = trimToNull(raw);
        if (value == null) {
            return null;
        }
        String lower = value.toLowerCase(Locale.ROOT)
            .replace('-', ' ')
            .replace('_', ' ')
            .trim();
        String compact = lower.replace(" ", "");
        if (compact.matches("[ymwdh]")) {
            return switch (compact) {
                case "y" -> "YEAR";
                case "m" -> "MONTH";
                case "w" -> "WEEK";
                case "d" -> "DAY";
                case "h" -> "HOUR";
                default -> null;
            };
        }
        if (lower.contains("per hour") || lower.contains("hourly")
            || lower.contains("an hour") || lower.contains("/hour")
            || lower.contains("/hr") || lower.contains("1 hour")) {
            return "HOUR";
        }
        if (lower.contains("per day") || lower.contains("daily")
            || lower.contains("a day") || lower.contains("/day")
            || lower.contains("1 day")) {
            return "DAY";
        }
        if (lower.contains("per week") || lower.contains("weekly")
            || lower.contains("a week") || lower.contains("/week")
            || lower.contains("1 week")) {
            return "WEEK";
        }
        if (lower.contains("per month") || lower.contains("monthly")
            || lower.contains("a month") || lower.contains("/month")
            || lower.contains("1 month")) {
            return "MONTH";
        }
        if (lower.contains("per year") || lower.contains("yearly")
            || lower.contains("annual") || lower.contains("annum")
            || lower.contains("a year") || lower.contains("/year")
            || lower.contains("/yr") || lower.contains("1 year")
            || lower.contains("p.a")) {
            return "YEAR";
        }
        return null;
    }

    /** True for "1", "true" or a real boolean; used for provider flags. */
    public static boolean truthy(JsonNode value) {
        if (value == null || value.isMissingNode() || value.isNull()) {
            return false;
        }
        if (value.isBoolean()) {
            return value.asBoolean();
        }
        String text = value.asText("").trim();
        return "1".equals(text) || "true".equalsIgnoreCase(text) || "yes".equalsIgnoreCase(text);
    }

    private static BigDecimal parseAmount(String raw, String suffix) {
        String value = raw == null ? "" : raw.replace('\u00a0', ' ').replace(" ", "");
        if (value.isEmpty()) {
            return null;
        }
        int lastComma = value.lastIndexOf(',');
        int lastDot = value.lastIndexOf('.');
        if (lastComma >= 0 && lastDot >= 0) {
            char decimal = lastComma > lastDot ? ',' : '.';
            char thousands = decimal == ',' ? '.' : ',';
            value = value.replace(String.valueOf(thousands), "");
            if (decimal == ',') {
                value = value.replace(',', '.');
            }
        } else if (lastComma >= 0) {
            value = value.length() - lastComma - 1 == 3
                ? value.replace(",", "")
                : value.replace(',', '.');
        } else if (lastDot >= 0) {
            // "45.000" is a thousands group in much of Europe; "45.5" is a
            // decimal. Three trailing digits is the only safe distinction.
            if (value.length() - lastDot - 1 == 3) {
                value = value.replace(".", "");
            }
        }
        try {
            BigDecimal amount = new BigDecimal(value);
            if (suffix != null && !suffix.isEmpty()) {
                amount = amount.multiply(BigDecimal.valueOf(1000));
            }
            return positive(amount);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static BigDecimal positive(BigDecimal value) {
        if (value == null || value.signum() <= 0 || value.compareTo(MAX_MONEY) > 0) {
            return null;
        }
        return value.setScale(2, RoundingMode.HALF_UP);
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
