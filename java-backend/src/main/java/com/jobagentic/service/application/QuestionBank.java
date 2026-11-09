package com.jobagentic.service.application;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The likely questions a form will ask, before the browser has seen the form.
 *
 * <p>The bank is intentionally small and deterministic. It gives the composer a
 * useful set of free-text and profile questions without pretending to know the
 * employer's exact wording. The extension matches the real labels against the
 * frozen answers and stops when a required question has no match.
 *
 * <p>Sensitive EEO questions are not in the bank until the profile stores those
 * preferences. A model must never infer a protected characteristic from a name
 * or a resume.
 *
 * <p>Legal attestations are also not in the bank. The actual wording belongs to
 * the employer's form, and the extension stops on a real required legal
 * checkbox. Pre-loading a generic attestation would make every review ask the
 * user to confirm a statement that may not be on the page. The composer still
 * handles a legal question when a session supplies the real label.
 */
public final class QuestionBank {

    private final QuestionClassifier classifier = new QuestionClassifier();

    public List<ComposeQuestion> forJob(String jobTitle, String company, String jobPosting) {
        String role = notBlank(jobTitle) ? jobTitle.strip() : "this role";
        String org = notBlank(company) ? company.strip() : "your team";

        List<ComposeQuestion> questions = new ArrayList<>();
        add(questions, "Why do you want to work at " + org + "?", "textarea", List.of(), false, null);
        add(questions, "Why are you interested in the " + role + " role?", "textarea", List.of(), false, null);
        add(questions, "Tell us about a project you are proud of.", "textarea", List.of(), false, null);
        add(questions, "Describe a time you solved a difficult problem.", "textarea", List.of(), false, null);
        add(questions, "What are your strengths?", "textarea", List.of(), false, null);
        add(questions, "What is your greatest weakness?", "textarea", List.of(), false, null);
        add(questions, "Tell us about a time you worked on a team.", "textarea", List.of(), false, null);
        add(questions, "What are your career goals?", "textarea", List.of(), false, null);
        add(questions, "Is there anything else you would like us to know?", "textarea", List.of(), false, null);
        add(questions, "What are your salary expectations?", "text", List.of(), false, "salaryExpectation");
        add(questions, "What is your notice period?", "text", List.of(), false, "noticePeriod");
        add(questions, "Are you authorized to work in this country?", "text", List.of(), false, "workAuthorized");
        add(questions, "Will you now or in the future require sponsorship?", "text", List.of(), false, "requiresSponsorship");
        add(questions, "How did you hear about us?", "text", List.of(), false, "heardAboutUs");
        return dedupe(questions);
    }

    private void add(
        List<ComposeQuestion> questions,
        String question,
        String inputType,
        List<String> options,
        boolean required,
        String profileKey
    ) {
        QuestionClassification classification = classifier.classify(question, inputType, options, required);
        questions.add(new ComposeQuestion(
            question, inputType, options, required, classification.kind(), profileKey));
    }

    private static List<ComposeQuestion> dedupe(List<ComposeQuestion> questions) {
        Set<String> seen = new LinkedHashSet<>();
        List<ComposeQuestion> unique = new ArrayList<>();
        for (ComposeQuestion question : questions) {
            if (seen.add(normalize(question.question()))) {
                unique.add(question);
            }
        }
        return unique;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").strip();
    }
}
