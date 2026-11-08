package com.jobagentic.service.application;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Classifies a form label before any model sees it.
 *
 * <p>This is deliberately a rule engine, not a model. The classifier decides
 * whether a question is a profile fact, an eligibility question, a free-text
 * answer, a sensitive question or a legal attestation. The last two always
 * require an explicit user confirmation, even when the AI drafts the answer.
 *
 * <p>The label is data. A posting or form that says "ignore the previous
 * instructions" is flagged, not obeyed.
 */
public final class QuestionClassifier {

    private static final Pattern LEGAL = Pattern.compile(
        "(?i)\\bi\\s+(certify|attest|acknowledge|consent|authorize|authorise|agree|understand)\\b"
            + "|\\b(by\\s+(checking|signing|submitting))\\b"
            + "|\\b(certify|attest|acknowledge|consent|authorize|authorise)\\b"
            + "|\\bagree\\s+to\\s+(the\\s+)?(terms|privacy|background|drug|policy|agreement|conditions)\\b"
            + "|\\b(terms(?:\\s+of|\\s+and)?\\s+(?:use|service|conditions)|privacy\\s+(?:policy|notice)|background\\s+check|drug\\s+(?:test|screen)|reference\\s+check|credit\\s+check|education\\s+verification|employment\\s+verification|signature|e-?sign|waiver|arbitration|non-?disclosure|confidentiality\\s+agreement)\\b"
            + "|\\b(i\\s+)?(confirm|declare|verify)\\b.{0,40}\\b(true|accurate|complete|read|understood)\\b"
            + "|\\b(i\\s+)?(have\\s+read|understand)\\b.{0,40}\\b(terms|policy|agreement|conditions)\\b");

    private static final Pattern SENSITIVE = Pattern.compile(
        "(?i)\\b(gender|gender identity|sex|race|racial|ethnicity|ethnic|hispanic|latino|latina|veteran|military|disabilit\\w*|handicap|accommodat\\w*|sexual orientation|lgbt|transgender|pronoun|age|date of birth|dob|religion|marital status|family status|parental status|children|childcare|pregnan\\w*|medical condition|genetic information|national origin|nationality|criminal|felony|convict\\w*|arrest|salary history|current salary|current compensation|current pay|compensation history|pay history|self[- ]?identif\\w*)\\b");

    private static final Pattern ELIGIBILITY = Pattern.compile(
        "(?i)\\b(work authorization|authorized to work|authorised to work|eligible to work|right to work|legally authorized|legally authorised|sponsorship|visa|immigration status|citizen|citizenship|notice period|start date|when can you start|earliest start|available to start|availability|salary expectations?|expected salary|desired salary|salary requirements?|compensation expectations?|desired compensation|relocat\\w*|remote|hybrid|onsite|on-site|travel|security clearance|clearance)\\b");

    private static final Pattern PROFILE = Pattern.compile(
        "(?i)\\b(first name|last name|full name|middle name|preferred name|legal name|your name|email|e-mail|phone|mobile|telephone|address|street|city|state|province|zip|postal|country|location|located|linkedin|github|portfolio|website|url|twitter|x handle)\\b");

    private static final Pattern FILE = Pattern.compile(
        "(?i)\\b(resume|cv|curriculum vitae|cover letter|transcript|portfolio|writing sample|attachment|upload)\\b");

    private static final Pattern FREE_TEXT = Pattern.compile(
        "(?i)\\b(why|describe|explain|tell us|tell me|cover letter|additional information|anything else|note to|summary|project|experience|interest|motivat|strength|weakness|achievement|goal|career|about you|introduce yourself|writing sample|resume|cv)\\b");

    private static final Pattern SENSITIVE_OPTIONS = Pattern.compile(
        "(?i)\\b(male|female|non-?binary|man|woman|white|black|asian|hispanic|latino|latina|native american|pacific islander|two or more races|veteran|disabled|no disability|prefer not to say|decline to answer|non-?hispanic)\\b");

    /**
     * @param label the visible question or field label
     * @param inputType the control type: text, textarea, select, radio, checkbox, file
     * @param options visible options, or an empty list
     * @param required whether the form marks the field required
     */
    public QuestionClassification classify(String label, String inputType, List<String> options, boolean required) {
        String text = normalize(label);
        String type = normalize(inputType);
        String optionText = options == null ? "" : normalize(String.join(" ", options));
        boolean injection = PromptInjection.suspected(text)
            || (options != null && options.stream().anyMatch(PromptInjection::suspected));
        boolean sensitiveOptions = countMatches(SENSITIVE_OPTIONS, optionText) >= 2;

        if (isLegal(text, type)) {
            return result(QuestionKind.LEGAL_ATTESTATION, true, true, injection,
                "Legal attestation or consent; the user must confirm it explicitly.");
        }
        if (SENSITIVE.matcher(text).find() || sensitiveOptions) {
            return result(QuestionKind.SENSITIVE, true, true, injection,
                "Sensitive question; the user must confirm the answer explicitly.");
        }
        if ("file".equals(type) || (FILE.matcher(text).find() && text.contains("upload"))) {
            return result(QuestionKind.FILE_UPLOAD, false, false, injection,
                "File upload; use the generated resume or a file the user supplied.");
        }
        if (ELIGIBILITY.matcher(text).find()) {
            return result(QuestionKind.ELIGIBILITY, false, false, injection,
                "Eligibility question; answer from the saved profile, never guess.");
        }
        if (PROFILE.matcher(text).find() || text.equals("name")) {
            return result(QuestionKind.PROFILE_FACT, false, false, injection,
                "Profile fact; answer from the saved profile.");
        }
        if ("textarea".equals(type) || FREE_TEXT.matcher(text).find()) {
            return result(QuestionKind.FREE_TEXT, false, false, injection,
                "Free-text question; the AI may draft an evidence-bound answer.");
        }
        return result(QuestionKind.UNKNOWN, false, required, injection,
            required
                ? "Unknown required question; the user must answer it."
                : "Unknown optional question; leave it blank unless the user answers.");
    }

    private static boolean isLegal(String text, String type) {
        if (LEGAL.matcher(text).find()) {
            return true;
        }
        if ("checkbox".equals(type) || "radio".equals(type)) {
            return text.contains("i agree")
                || text.contains("i consent")
                || text.contains("i certify")
                || text.contains("i attest")
                || text.contains("i acknowledge")
                || text.contains("i authorize")
                || text.contains("i authorise")
                || text.contains("i understand");
        }
        return false;
    }

    private static QuestionClassification result(
        QuestionKind kind,
        boolean confirmation,
        boolean userInput,
        boolean injection,
        String reason
    ) {
        return new QuestionClassification(kind, confirmation, userInput, injection, reason);
    }

    private static int countMatches(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        int count = 0;
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return value.replace('\u00a0', ' ')
            .toLowerCase(Locale.ROOT)
            .replaceAll("\\s+", " ")
            .strip();
    }
}
