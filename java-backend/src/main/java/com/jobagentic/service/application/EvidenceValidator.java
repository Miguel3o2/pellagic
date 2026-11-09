package com.jobagentic.service.application;

import com.jobagentic.service.ResumeEditGuard;
import com.jobagentic.util.SkillDefinition;
import com.jobagentic.util.SkillsConstants;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks a composed application against the evidence the user actually has.
 *
 * <p>The model is asked to be truthful, but asking is not a control. This class
 * is the control: every resume change must name a line from the original resume
 * or profile, every word outside a bracketed insertion must already exist in
 * that evidence, and every answer fact must be supported by the candidate's own
 * material. A posting can support a statement about the company, never a claim
 * about the candidate.
 *
 * <p>The check is deterministic and conservative. A false alarm costs a draft;
 * a false pass can put a claim on an application that the user cannot defend.
 */
public final class EvidenceValidator {

    private static final Pattern BRACKETED = Pattern.compile("\\[([^\\[\\]]*)\\]");
    private static final Pattern YEAR = Pattern.compile("\\b(?:19|20)\\d{2}\\b");
    private static final Pattern NUMBER = Pattern.compile("\\b\\d+(?:[.,]\\d+)?");
    private static final Pattern CREDENTIAL = Pattern.compile(
        "(?i)\\b(certified|certification|bachelor|bachelors|master|masters|phd|ph\\.d|mba|degree|license|licensed|clearance)\\b");
    private static final Pattern FIRST_PERSON_CLAIM = Pattern.compile(
        "(?i)\\b(i|my)\\b.{0,40}\\b(have|had|built|led|worked|developed|managed|created|designed|used|implemented|ran|shipped|experience|years)\\b");
    private static final Pattern PROPER_NOUN = Pattern.compile("\\b[A-Z][a-zA-Z0-9+#.-]{1,}\\b");
    private static final Set<String> COMMON_CAPITALIZED = Set.of(
        "My", "The", "An", "This", "That", "These", "Those", "We", "You", "Your", "Our",
        "Yes", "No", "Please", "Thank", "Dear", "Sincerely", "Regards", "Mr", "Ms", "Mrs", "Dr",
        "It", "As", "At", "In", "On", "For", "With", "To", "From", "By", "If", "When", "While",
        "After", "Before", "During", "Because", "However", "Additionally", "Moreover", "Finally",
        "First", "Second", "Third", "Also", "But", "And", "Or", "So", "Yet", "Not", "All", "Some",
        "Many", "Most", "More", "Less", "Very", "Just", "Only", "Even", "Still", "Already", "Always",
        "Never", "Often", "Sometimes", "Usually", "Here", "There", "Where", "What", "Which", "Who",
        "Why", "How", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday",
        "January", "February", "March", "April", "May", "June", "July", "August", "September",
        "October", "November", "December", "US", "USA", "UK", "EU", "U.S.", "U.K.", "E.U.",
        "Remote", "Hybrid", "Onsite", "On-site", "Remote-first", "Full", "Part", "Time",
        "Full-time", "Part-time", "Contract", "Internship");

    /**
     * Validates both halves of a composed packet.
     */
    public ValidationResult validate(
        String resume,
        Map<String, String> profile,
        String jobPosting,
        List<ResumeChange> changes,
        List<AnswerDraft> answers
    ) {
        ValidationResult resumeResult = validateResumeChanges(resume, profile, changes);
        ValidationResult answerResult = validateAnswers(resume, profile, jobPosting, answers);
        List<String> violations = new ArrayList<>(resumeResult.violations());
        violations.addAll(answerResult.violations());
        List<String> flags = new ArrayList<>(resumeResult.flags());
        flags.addAll(answerResult.flags());
        return new ValidationResult(violations.isEmpty(), violations, flags);
    }

    /**
     * Validates a draft before the user has confirmed sensitive or legal items.
     *
     * <p>The evidence and fact rules are the same as the final gate. The only
     * difference is that an unconfirmed sensitive or legal item is a flag for
     * the review screen, not a violation: the composer is allowed to show the
     * draft so a person can confirm it. A blank answer makes no claim and is
     * therefore skipped by the evidence checks.
     */
    public ValidationResult validateDraft(
        String resume,
        Map<String, String> profile,
        String jobPosting,
        List<ResumeChange> changes,
        List<AnswerDraft> answers
    ) {
        ValidationResult resumeResult = validateResumeChanges(resume, profile, changes);
        ValidationResult answerResult = validateAnswers(resume, profile, jobPosting, answers, false);
        List<String> violations = new ArrayList<>(resumeResult.violations());
        violations.addAll(answerResult.violations());
        List<String> flags = new ArrayList<>(resumeResult.flags());
        flags.addAll(answerResult.flags());
        return new ValidationResult(violations.isEmpty(), violations, flags);
    }

    public ValidationResult validateResumeChanges(
        String resume,
        Map<String, String> profile,
        List<ResumeChange> changes
    ) {
        List<String> violations = new ArrayList<>();
        List<String> flags = new ArrayList<>();
        String original = safe(resume);
        Map<String, String> facts = profile == null ? Map.of() : profile;

        if (changes != null) {
            for (int i = 0; i < changes.size(); i++) {
                ResumeChange change = changes.get(i);
                String where = "change " + (i + 1);
                if (change == null) {
                    violations.add(where + " is missing");
                    continue;
                }
                if (change.kind() == null) {
                    violations.add(where + " has no kind");
                }
                if (change.confidence() < 0.0 || change.confidence() > 1.0) {
                    violations.add(where + " has confidence outside 0..1");
                }

                String before = safe(change.before());
                String after = safe(change.after());
                String evidence = safe(change.evidence());

                if (change.kind() != ResumeChangeKind.REMOVE && after.isBlank()) {
                    violations.add(where + " has no replacement text");
                }
                if (evidence.isBlank()) {
                    violations.add(where + " has no evidence");
                } else if (!supportedBy(evidence, original, facts, "")) {
                    violations.add(where + " cites evidence that is not in the resume or profile: "
                        + preview(evidence));
                }
                if (!before.isBlank()
                    && !containsNormalized(original, before)
                    && !containsNormalized(profileValues(facts), before)) {
                    violations.add(where + " refers to text that is not in the resume: " + preview(before));
                }
                if (count(after, '[') != count(after, ']')) {
                    violations.add(where + " has unbalanced square brackets");
                }

                List<String> brackets = brackets(after);
                if (!brackets.isEmpty()) {
                    flags.add("bracketed_addition");
                    if (!change.requiresUserAcceptance()) {
                        violations.add(where + " contains a bracketed addition that is not marked for user acceptance");
                    }
                    for (String bracket : brackets) {
                        if (hasFactToken(bracket) && !supportedBy(bracket, original, facts, "")) {
                            flags.add("bracketed_fact_addition");
                        }
                    }
                }

                String unmarked = BRACKETED.matcher(after).replaceAll(" ");
                Set<String> novel = novelWords(
                    unmarked,
                    original + "\n" + before + "\n" + evidence + "\n" + profileValues(facts));
                if (!novel.isEmpty()) {
                    violations.add(where + " introduces words not supported by the evidence: " + preview(novel));
                }
                if (PromptInjection.suspected(after) || PromptInjection.suspected(evidence)) {
                    flags.add("prompt_injection_suspected");
                }
            }
        }

        return new ValidationResult(violations.isEmpty(), violations, flags);
    }

    public ValidationResult validateAnswers(
        String resume,
        Map<String, String> profile,
        String jobPosting,
        List<AnswerDraft> answers
    ) {
        return validateAnswers(resume, profile, jobPosting, answers, true);
    }

    private ValidationResult validateAnswers(
        String resume,
        Map<String, String> profile,
        String jobPosting,
        List<AnswerDraft> answers,
        boolean requireConfirmation
    ) {
        List<String> violations = new ArrayList<>();
        List<String> flags = new ArrayList<>();
        String candidate = safe(resume) + "\n" + profileValues(profile);
        String posting = safe(jobPosting);
        if (PromptInjection.suspected(posting)) {
            flags.add("prompt_injection_suspected");
        }

        if (answers != null) {
            for (int i = 0; i < answers.size(); i++) {
                AnswerDraft answer = answers.get(i);
                String where = "answer " + (i + 1);
                if (answer == null) {
                    violations.add(where + " is missing");
                    continue;
                }

                String question = safe(answer.question());
                String text = safe(answer.answer());
                if (question.isBlank()) {
                    violations.add(where + " has no question");
                }
                if (answer.source() == null) {
                    violations.add(where + " has no source");
                }
                if (answer.questionKind() == null) {
                    violations.add(where + " has no question kind");
                }
                if (answer.confidence() < 0.0 || answer.confidence() > 1.0) {
                    violations.add(where + " has confidence outside 0..1");
                }
                boolean sensitiveOrLegal = answer.questionKind() == QuestionKind.SENSITIVE
                    || answer.questionKind() == QuestionKind.LEGAL_ATTESTATION;
                if (text.isBlank()) {
                    flags.add("blank_answer");
                    flags.add("requires_user_input");
                    if (sensitiveOrLegal && requireConfirmation && !answer.explicitlyConfirmed()) {
                        violations.add(where
                            + " is sensitive or legal and has not been explicitly confirmed by the user");
                    }
                    continue;
                }
                if (sensitiveOrLegal && !answer.explicitlyConfirmed()) {
                    if (requireConfirmation) {
                        violations.add(where
                            + " is sensitive or legal and has not been explicitly confirmed by the user");
                    } else {
                        flags.add("requires_confirmation");
                    }
                }

                boolean legalDraft = !requireConfirmation
                    && answer.questionKind() == QuestionKind.LEGAL_ATTESTATION;
                List<String> evidence = answer.evidence() == null ? List.of() : answer.evidence();
                List<String> candidateEvidence = new ArrayList<>();
                for (String line : evidence) {
                    if (line != null && !line.isBlank() && supportedBy(line, candidate, Map.of(), "")) {
                        candidateEvidence.add(line);
                    }
                }

                if (answer.source() == AnswerSource.PROFILE) {
                    if (evidence.isEmpty() || evidence.stream().allMatch(line -> line == null || line.isBlank())) {
                        violations.add(where + " is a profile answer with no profile evidence");
                    } else {
                        boolean supported = false;
                        for (String line : evidence) {
                            if (line != null && !line.isBlank() && profileSupports(text, line, profile)) {
                                supported = true;
                                break;
                            }
                        }
                        if (!supported) {
                            violations.add(where
                                + " is marked as a profile fact but is not supported by the named profile evidence");
                        }
                    }
                } else {
                    if (!legalDraft
                        && (evidence.isEmpty() || evidence.stream().allMatch(line -> line == null || line.isBlank()))) {
                        violations.add(where + " has no evidence");
                    }
                    for (String line : evidence) {
                        if (line == null || line.isBlank()) {
                            continue;
                        }
                        if (answer.source() == AnswerSource.JOB_POSTING) {
                            if (!supportedBy(line, "", Map.of(), posting)) {
                                violations.add(where + " cites evidence that is not in the posting: "
                                    + preview(line));
                            }
                        } else if (!supportedBy(line, candidate, Map.of(), posting)) {
                            violations.add(where
                                + " cites evidence that is not in the resume, profile or posting: "
                                + preview(line));
                        }
                    }
                    if (answer.source() == AnswerSource.RESUME) {
                        for (String line : evidence) {
                            if (line != null && !line.isBlank() && !supportedBy(line, candidate, Map.of(), "")) {
                                violations.add(where
                                    + " cites a resume answer from a source other than the resume: "
                                    + preview(line));
                            }
                        }
                    }
                    if (answer.source() == AnswerSource.MODEL
                        && candidateEvidence.isEmpty()
                        && !legalDraft) {
                        violations.add(where + " is a model answer with no resume or profile evidence");
                    }
                }

                String factSource;
                if (answer.source() == AnswerSource.JOB_POSTING) {
                    factSource = posting + "\n" + String.join("\n", evidence);
                    if (FIRST_PERSON_CLAIM.matcher(text).find()) {
                        violations.add(where
                            + " is marked as a posting answer but makes a claim about the candidate");
                    }
                } else {
                    factSource = candidate + "\n" + String.join("\n", candidateEvidence);
                }

                Set<String> facts = newFacts(text, factSource);
                if (!facts.isEmpty()) {
                    violations.add(where + " introduces facts not supported by the evidence: "
                        + preview(facts));
                }

                if (!legalDraft) {
                    Set<String> names = unsupportedProperNouns(text, factSource);
                    if (!names.isEmpty()) {
                        violations.add(where + " introduces names not supported by the evidence: "
                            + preview(names));
                    }
                }

                if (PromptInjection.suspected(question)
                    || PromptInjection.suspected(text)
                    || evidence.stream().anyMatch(PromptInjection::suspected)) {
                    flags.add("prompt_injection_suspected");
                }
            }
        }

        return new ValidationResult(violations.isEmpty(), violations, flags);
    }

    private static boolean supportedBy(
        String evidence,
        String resume,
        Map<String, String> profile,
        String jobPosting
    ) {
        String needle = normalize(evidence);
        if (needle.isBlank()) {
            return false;
        }
        if (normalize(resume).contains(needle)) {
            return true;
        }
        if (profile != null) {
            for (String value : profile.values()) {
                if (value != null && normalize(value).contains(needle)) {
                    return true;
                }
            }
        }
        return jobPosting != null
            && !jobPosting.isBlank()
            && normalize(jobPosting).contains(needle);
    }

    private static boolean profileSupports(String answer, String evidence, Map<String, String> profile) {
        if (profile == null) {
            return false;
        }
        String value = normalize(answer);
        String named = normalize(evidence);
        if (value.isBlank() || named.isBlank()) {
            return false;
        }
        for (Map.Entry<String, String> entry : profile.entrySet()) {
            String key = normalize(entry.getKey());
            String fact = normalize(entry.getValue());
            if (key.isBlank() || fact.isBlank()) {
                continue;
            }
            // The evidence must name the field, not just repeat a value that
            // another field happens to share. "No" is not evidence for a
            // work-authorization answer when the "No" came from sponsorship.
            if (!named.contains(key)) {
                continue;
            }
            if (fact.equals(value) || fact.contains(value) || value.contains(fact)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> novelWords(String candidate, String source) {
        Set<String> claimed = ResumeEditGuard.contentWords(candidate);
        Set<String> evidenced = ResumeEditGuard.contentWords(source);
        Set<String> novel = new LinkedHashSet<>(claimed);
        novel.removeAll(evidenced);
        return novel;
    }

    private static Set<String> newFacts(String candidate, String source) {
        Set<String> facts = new LinkedHashSet<>();
        for (String year : matches(YEAR, candidate)) {
            if (!containsToken(source, year)) {
                facts.add(year);
            }
        }
        for (String number : matches(NUMBER, candidate)) {
            if (!containsToken(source, number)) {
                facts.add(number);
            }
        }
        for (String credential : matches(CREDENTIAL, candidate)) {
            if (!containsToken(source, credential)) {
                facts.add(credential);
            }
        }
        for (SkillDefinition skill : SkillsConstants.SKILLS) {
            if (containsSkill(candidate, skill) && !containsSkill(source, skill)) {
                facts.add(skill.getTerm());
            }
        }
        return facts;
    }

    private static Set<String> unsupportedProperNouns(String text, String source) {
        Set<String> missing = new LinkedHashSet<>();
        Matcher matcher = PROPER_NOUN.matcher(safe(text));
        while (matcher.find()) {
            String noun = matcher.group();
            if (COMMON_CAPITALIZED.contains(noun) || supportedProperNoun(noun, source)) {
                continue;
            }
            missing.add(noun);
        }
        return missing;
    }

    private static boolean supportedProperNoun(String noun, String source) {
        if (containsToken(source, noun)) {
            return true;
        }
        for (SkillDefinition skill : SkillsConstants.SKILLS) {
            boolean matches = containsTerm(noun, skill.getTerm());
            if (!matches && skill.getAliases() != null) {
                for (String alias : skill.getAliases()) {
                    if (containsTerm(noun, alias)) {
                        matches = true;
                        break;
                    }
                }
            }
            if (matches && containsSkill(source, skill)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasFactToken(String text) {
        if (YEAR.matcher(text).find() || NUMBER.matcher(text).find() || CREDENTIAL.matcher(text).find()) {
            return true;
        }
        for (SkillDefinition skill : SkillsConstants.SKILLS) {
            if (containsSkill(text, skill)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsSkill(String text, SkillDefinition skill) {
        if (skill == null) {
            return false;
        }
        if (containsTerm(text, skill.getTerm())) {
            return true;
        }
        if (skill.getAliases() != null) {
            for (String alias : skill.getAliases()) {
                if (containsTerm(text, alias)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean containsTerm(String text, String term) {
        if (text == null || term == null || term.isBlank()) {
            return false;
        }
        String needle = term.strip();
        if (needle.isEmpty()) {
            return false;
        }
        Pattern pattern = Pattern.compile(
            "(?i)(?<![a-z0-9])" + Pattern.quote(needle) + "(?![a-z0-9])");
        return pattern.matcher(text).find();
    }

    private static boolean containsToken(String text, String token) {
        if (text == null || token == null || token.isBlank()) {
            return false;
        }
        Pattern pattern = Pattern.compile(
            "(?i)(?<![a-z0-9])" + Pattern.quote(token) + "(?![a-z0-9])");
        return pattern.matcher(text).find();
    }

    private static boolean containsNormalized(String haystack, String needle) {
        String text = normalize(haystack);
        String value = normalize(needle);
        return !value.isBlank() && text.contains(value);
    }

    private static List<String> matches(Pattern pattern, String text) {
        List<String> found = new ArrayList<>();
        Matcher matcher = pattern.matcher(safe(text));
        while (matcher.find()) {
            found.add(matcher.group());
        }
        return found;
    }

    private static List<String> brackets(String text) {
        List<String> found = new ArrayList<>();
        Matcher matcher = BRACKETED.matcher(safe(text));
        while (matcher.find()) {
            found.add(matcher.group(1));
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

    private static String profileValues(Map<String, String> profile) {
        if (profile == null || profile.isEmpty()) {
            return "";
        }
        StringBuilder values = new StringBuilder();
        for (String value : profile.values()) {
            if (value != null && !value.isBlank()) {
                if (values.length() > 0) {
                    values.append('\n');
                }
                values.append(value);
            }
        }
        return values.toString();
    }

    private static String preview(String text) {
        String clean = safe(text).replaceAll("\\s+", " ").strip();
        return clean.length() <= 80 ? clean : clean.substring(0, 77) + "...";
    }

    private static String preview(Set<String> values) {
        return preview(String.join(", ", values));
    }

    private static String safe(String text) {
        return text == null ? "" : text;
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
