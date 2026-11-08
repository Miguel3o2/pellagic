package com.jobagentic.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Holds the optional AI editor to the rule the rest of the product already keeps:
 * nothing reaches a resume as a fact unless the person can defend it.
 *
 * <p>The model is asked to hand back the resume it was given and to wrap every
 * word it <em>adds</em> in square brackets — {@code [Kubernetes]} — which is the
 * convention the panel promises with "Insertions marked in [brackets]". Asking
 * nicely is not enough: a model that decides to rewrite the resume in its own
 * words produces a document that reads as fact and is not. So the draft is
 * checked here first.
 *
 * <p>The check is blunt on purpose, and it is not another model:
 *
 * <ol>
 *   <li>Markdown is stripped, because a resume is plain text and the markdown
 *       is the editor's habit rather than the applicant's.</li>
 *   <li>Every bracketed span is removed. That is the material the model is
 *       allowed to have invented, and it is the material the panel marks.</li>
 *   <li>What remains must be built from words the original already used. A word
 *       left outside the brackets that the resume never contained is an
 *       unmarked invention.</li>
 *   <li>Every word the original used must still be present. An editor that only
 *       adds cannot lose a line.</li>
 * </ol>
 *
 * <p>Rules 3 and 4 compare sets of words, not strings, so reordering, casing,
 * punctuation and dash style cannot trip them — only a change of substance can.
 * When a draft fails, the caller discards it and returns the deterministic
 * editor's work instead. A false alarm therefore costs the user a model-written
 * draft, never a correct resume.
 */
public final class ResumeEditGuard {

    /** A code-fence line. Providers wrap an answer in one out of habit. */
    private static final Pattern FENCE_LINE = Pattern.compile("^[ \\t]*`{3,}.*$");

    /** One bracketed span: the model's declared additions. */
    private static final Pattern BRACKETED = Pattern.compile("\\[[^\\[\\]]*\\]");

    private static final Pattern HEADING = Pattern.compile("^[ \\t]*#{1,6}[ \\t]*(.+?)[ \\t]*$");

    /** A horizontal rule. A document divider, never resume content. */
    private static final Pattern RULE = Pattern.compile("^[ \\t]*([-*_])[ \\t]*\\1[ \\t]*\\1[ \\t]*.*$");

    private static final Pattern EMPHASIS = Pattern.compile("\\*\\*|__|~~|`");

    private static final Pattern QUOTE = Pattern.compile("^[ \\t]*>[ \\t]?");

    /**
     * The words the two rules compare. Two characters or more, so short skill
     * tokens — SQL, AWS, GCP, NLP, RAG, Go, S3 — are checked too. The function
     * words below keep ordinary articles and connectors from making an honest
     * rewrite look like a fabrication.
     */
    private static final Pattern WORD = Pattern.compile("[a-z0-9+#]{2,}");

    /**
     * Words a model may vary without changing what is being claimed. Kept to
     * function words and common connectors: everything with meaning is checked.
     */
    private static final Set<String> FUNCTION_WORDS = Set.of(
        "a", "all", "am", "an", "and", "any", "are", "as", "at", "be", "been", "being",
        "but", "by", "can", "could", "did", "do", "does", "for", "from", "had", "has",
        "have", "he", "her", "here", "him", "his", "how", "if", "in", "into", "is",
        "it", "its", "may", "me", "might", "must", "my", "no", "nor", "not", "of",
        "off", "on", "onto", "or", "our", "out", "over", "per", "shall", "she",
        "should", "so", "some", "such", "than", "that", "the", "their", "them", "then",
        "there", "these", "they", "this", "those", "to", "too", "under", "up", "us",
        "very", "via", "was", "we", "were", "what", "when", "where", "which", "while",
        "who", "why", "will", "with", "would", "yet", "you", "your", "about", "after",
        "also", "before", "both", "each", "more", "most", "only", "same", "well");

    /** Openers a model adds in front of the resume. Not resume content. */
    private static final List<Pattern> PREAMBLE = List.of(
        Pattern.compile("(?i)^here (is|are)\\b.*$"),
        Pattern.compile("(?i)^sure[,!.]?\\b.*$"),
        Pattern.compile("(?i)^certainly\\b.*$"),
        Pattern.compile("(?i)^below is\\b.*$"),
        Pattern.compile("(?i)^(improved|edited|revised|updated|the) ?(resume|version)\\b.*$"),
        Pattern.compile("(?i)^i(?:'ve| have)\\b.*$"));

    /**
     * How many unmarked words a draft may contain that the resume never used.
     * Zero: the convention being enforced is that an addition is bracketed,
     * and one unmarked invention is a claim the applicant did not make.
     */
    private static final int NOVEL_WORD_BUDGET = 0;

    private static final int MAX_PREAMBLE_LENGTH = 120;

    private ResumeEditGuard() {
    }

    /**
     * Turns a provider's answer into plain resume text: drops a chat opener,
     * removes markdown, unwraps a code fence. Returns plain text; the caller
     * still has to put it through {@link #violations}.
     */
    public static String sanitize(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.replace("\r\n", "\n").replace('\r', '\n').replace('\u00a0', ' ');
        List<String> lines = new ArrayList<>(Arrays.asList(text.split("\n", -1)));

        int start = 0;
        while (start < lines.size() && lines.get(start).isBlank()) {
            start++;
        }
        if (start < lines.size() && looksLikePreamble(lines.get(start))) {
            start++;
        }

        List<String> kept = new ArrayList<>();
        for (int i = start; i < lines.size(); i++) {
            String line = lines.get(i);
            // A fence marks where the answer starts and stops. So does a
            // horizontal rule. Neither is a line of anyone's resume.
            if (FENCE_LINE.matcher(line).matches() || RULE.matcher(line).matches()) {
                continue;
            }
            line = QUOTE.matcher(line).replaceFirst("");
            Matcher heading = HEADING.matcher(line);
            if (heading.matches()) {
                // "### EXPERIENCE" is a section heading; the hashes are not.
                line = heading.group(1);
            }
            line = EMPHASIS.matcher(line).replaceAll("");
            kept.add(stripTrailing(line));
        }
        return join(kept).strip();
    }

    /**
     * The content words in a piece of text: lowercase, two characters or more,
     * with function words removed. The application guard uses the same notion
     * of a claim word, so the two checks cannot drift apart.
     */
    public static Set<String> contentWords(String text) {
        return words(text == null ? "" : text);
    }

    /**
     * The reasons this draft may not be shown as a resume, in words a user can
     * read. Empty means the draft only adds, and marks what it adds.
     */
    public static List<String> violations(String original, String edited) {
        List<String> problems = new ArrayList<>();
        if (edited == null || edited.isBlank()) {
            problems.add("it returned nothing usable");
            return problems;
        }
        if (count(edited, '[') != count(edited, ']')) {
            problems.add("its square brackets do not balance");
        }

        Set<String> claimed = words(unmarked(edited));
        Set<String> evidenced = words(unmarked(original));

        List<String> invented = new ArrayList<>();
        for (String word : claimed) {
            if (!evidenced.contains(word)) {
                invented.add(word);
            }
        }
        if (invented.size() > NOVEL_WORD_BUDGET) {
            problems.add("it wrote " + invented.size() + " word(s) the resume never used, outside any brackets: "
                + preview(invented));
        }

        List<String> dropped = new ArrayList<>();
        for (String word : evidenced) {
            if (!claimed.contains(word)) {
                dropped.add(word);
            }
        }
        if (!dropped.isEmpty()) {
            problems.add("it dropped " + dropped.size() + " word(s) the resume already had: " + preview(dropped));
        }

        return problems;
    }

    private static boolean looksLikePreamble(String line) {
        String trimmed = line.strip();
        if (trimmed.isEmpty() || trimmed.length() > MAX_PREAMBLE_LENGTH) {
            return false;
        }
        for (Pattern pattern : PREAMBLE) {
            if (pattern.matcher(trimmed).matches()) {
                return true;
            }
        }
        return false;
    }

    /** The text a draft is allowed to have invented left in it: none of it. */
    private static String unmarked(String text) {
        return BRACKETED.matcher(text).replaceAll(" ");
    }

    private static Set<String> words(String text) {
        Set<String> found = new LinkedHashSet<>();
        Matcher matcher = WORD.matcher(text.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            String word = matcher.group();
            if (!FUNCTION_WORDS.contains(word)) {
                found.add(word);
            }
        }
        return found;
    }

    private static int count(String text, char c) {
        int total = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == c) {
                total++;
            }
        }
        return total;
    }

    private static String stripTrailing(String line) {
        int end = line.length();
        while (end > 0 && (line.charAt(end - 1) == ' ' || line.charAt(end - 1) == '\t')) {
            end--;
        }
        return line.substring(0, end);
    }

    private static String join(List<String> lines) {
        return String.join("\n", lines);
    }

    private static String preview(List<String> words) {
        int shown = Math.min(words.size(), 5);
        String list = String.join(", ", words.subList(0, shown));
        return words.size() > shown ? list + ", ..." : list;
    }
}
