package com.jobagentic.util;

import com.jobagentic.model.KeywordStatus;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class EvaluationUtils {

    /**
     * The boundary before the local part is what keeps this linear. Without it
     * the engine retries at every character of a long run that has no {@code @},
     * which is quadratic; see {@link #containsEmail}.
     */
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
        "(?<![a-z0-9._%+-])[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}",
        Pattern.CASE_INSENSITIVE);

    public static String normalize(String text) {
        // Collapse all whitespace, not just the ends. Terms that open a line —
        // the resume's own title, a bullet's first word — are otherwise
        // invisible to the space-delimited checks. Mirrors src/lib/evaluate.ts.
        String normalized = (text == null ? "" : text).toLowerCase()
            .replace("\u2013", "-")
            .replace("\u2014", "-")
            .replaceAll("\\s+", " ");
        return " " + normalized + " ";
    }

    public static Integer yearsMentioned(String text) {
        Pattern pattern = Pattern.compile("(\\d+)\\s*\\+?\\s*(?:years|yrs)", Pattern.CASE_INSENSITIVE);
        Matcher matcher = pattern.matcher(text);
        List<Integer> values = new ArrayList<>();

        while (matcher.find()) {
            int value = Integer.parseInt(matcher.group(1));
            if (value > 0 && value < 50) {
                values.add(value);
            }
        }

        return values.isEmpty() ? null : Collections.max(values);
    }

    public static int resumeSeniority(String text) {
        String normalized = normalize(text);
        if (normalized.contains(" principal ")) return 5;
        if (normalized.contains(" staff ")) return 4;
        if (normalized.contains(" lead ")) return 4;
        if (normalized.contains(" senior ")) return 3;
        if (normalized.contains(" junior ") || normalized.contains(" intern ")) return 1;
        return 2;
    }

    /**
     * Longest key wins, so a label matches the most specific rank it contains.
     *
     * <p>The obvious loop returns whichever key happens to be visited first, and
     * "Mid-Senior" contains both "mid-senior" and "senior" — so the answer used to
     * depend on hash order. Java's {@code HashMap} does not promise one, which
     * means the same posting could be scored as rank 2 by one server process and
     * rank 3 by the next, and the TypeScript scorer agreed with neither reliably.
     * Choosing the longest match makes the answer a property of the data.
     *
     * <p>The map is insertion-ordered as well so that, even where two keys were
     * the same length, iteration is stable.
     */
    public static int jobSeniority(String label) {
        // A posting with no seniority is normal — the field is optional in the
        // model. Treat it as the middle rank rather than crashing the whole
        // evaluation on a null, which is what used to happen.
        String key = label == null ? "" : label.toLowerCase();

        String best = null;
        for (String candidate : SkillsConstants.SENIORITY_RANK.keySet()) {
            if (key.contains(candidate)
                && (best == null || candidate.length() > best.length())) {
                best = candidate;
            }
        }

        return best == null ? 3 : SkillsConstants.SENIORITY_RANK.get(best);
    }

    /**
     * True if the text contains something shaped like an email address.
     *
     * <p>Deliberately not the obvious {@code [A-Z0-9._%+-]+@...} pattern. That
     * one is quadratic: with no {@code @} in the text, the engine restarts the
     * scan at every character and re-consumes the rest of the run each time, so
     * a 100 KB resume took over a minute to reject. Requiring the character
     * before the local part to be a non-local character (or the start of the
     * text) means each run is consumed exactly once.
     *
     * <p>The answer is the same. If a match starts in the middle of a run of
     * local-part characters, the same match with the rest of that run prepended
     * is also a match, so testing only run starts loses nothing. Mirrors
     * {@code src/lib/evaluate.ts}.
     */
    public static boolean containsEmail(String text) {
        if (text == null) {
            return false;
        }
        return EMAIL_PATTERN.matcher(text).find();
    }
    /**
     * The sentence around the first occurrence of {@code needle}.
     *
     * <p>Ported exactly from {@code src/lib/evaluate.ts}. The split is on
     * whitespace that <em>follows</em> a sentence-ending character, so the
     * terminator stays with the sentence it ends. Splitting on the terminator
     * itself — which is what this used to do — drops the full stop and, worse,
     * cuts inside things like {@code example.com}, so the "sentence" quoted back
     * to the user started halfway through an email address.
     *
     * <p>Returns null when nothing matches, which the JSON layer then omits rather
     * than writing {@code null}: the TypeScript scorer leaves an undefined
     * evidence out of its output, and the two must agree to the byte.
     */
    public static String sentenceWindow(String text, String needle) {
        if (text == null || needle == null) {
            return null;
        }
        // Fixed-width lookbehind, so this compiles on any Java regex engine.
        String[] parts = text.split("(?<=[.!?\\n])\\s+");
        for (String part : parts) {
            if (containsTerm(part, needle)) {
                return part.replaceAll("\\s+", " ").trim();
            }
        }
        return null;
    }

    /**
     * Whether a whole term occurs, rather than a term-shaped run inside a longer
     * word. Mirrors {@code containsTerm} in {@code src/lib/evaluate.ts}. The
     * scorer used to use a plain substring test, so "storage" counted as RAG,
     * "research" as search and "philosophy" as HIPAA. Boundaries are
     * alphanumeric, which keeps "s3", "scikit-learn" and "a/b testing" working
     * while stopping those collisions.
     */
    public static boolean containsTerm(String haystack, String needle) {
        if (haystack == null || needle == null) {
            return false;
        }
        String text = haystack.toLowerCase(Locale.ROOT);
        String term = needle.trim().toLowerCase(Locale.ROOT);
        if (term.isEmpty() || term.length() > text.length()) {
            return false;
        }
        int from = 0;
        while (from <= text.length() - term.length()) {
            int at = text.indexOf(term, from);
            if (at < 0) {
                return false;
            }
            char before = at > 0 ? text.charAt(at - 1) : ' ';
            char after = at + term.length() < text.length() ? text.charAt(at + term.length()) : ' ';
            if (!isWordChar(before) && !isWordChar(after)) {
                return true;
            }
            from = at + 1;
        }
        return false;
    }

    private static boolean isWordChar(char ch) {
        return (ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9');
    }

    public static Map<String, Object> findSkill(String haystack, SkillDefinition skill) {
        List<String> needles = new ArrayList<>();
        needles.add(skill.getTerm());
        needles.addAll(Arrays.asList(skill.getAliases()));

        for (String needle : needles) {
            if (containsTerm(haystack, needle)) {
                String evidence = sentenceWindow(haystack, needle.trim());
                Map<String, Object> result = new HashMap<>();
                result.put("status", KeywordStatus.MATCHED);
                result.put("evidence", evidence);
                return result;
            }
        }

        String[] cousins = SkillsConstants.FAMILY_HITS.getOrDefault(skill.getTerm(), new String[0]);
        for (String cousin : cousins) {
            if (containsTerm(haystack, cousin)) {
                Map<String, Object> result = new HashMap<>();
                result.put("status", KeywordStatus.PARTIAL);
                return result;
            }
        }

        Map<String, Object> result = new HashMap<>();
        result.put("status", KeywordStatus.MISSING);
        return result;
    }

    public static int clamp(int n, int min, int max) {
        return Math.min(max, Math.max(min, n));
    }

    /**
     * Rounds the way the browser scorer does (Math.round) so that the same
     * resume and posting produce the same integer on either side of the API.
     * Java's (int) cast truncates, which would make the two disagree by a point.
     */
    public static int clamp(double n, int min, int max) {
        return (int) Math.round(Math.min(max, Math.max(min, n)));
    }

    public static String verdictFor(int score) {
        if (score >= 82) return "strong";
        if (score >= 70) return "good";
        if (score >= 58) return "fair";
        return "weak";
    }

    public static int coverageScore(List<Map<String, Object>> hits, List<String> families) {
        List<Map<String, Object>> subset = new ArrayList<>();
        for (Map<String, Object> hit : hits) {
            String term = (String) hit.get("term");
            SkillDefinition def = SkillsConstants.SKILLS.stream()
                .filter(s -> s.getTerm().equals(term))
                .findFirst()
                .orElse(null);
            if (def != null && families.contains(def.getFamily())) {
                subset.add(hit);
            }
        }

        if (subset.isEmpty()) return 62;

        double points = 0;
        for (Map<String, Object> hit : subset) {
            KeywordStatus status = (KeywordStatus) hit.get("status");
            if (status == KeywordStatus.MATCHED) {
                points += 1;
            } else if (status == KeywordStatus.PARTIAL) {
                points += 0.45;
            }
        }

        return clamp(38 + (points / subset.size()) * 62, 32, 96);
    }
}
