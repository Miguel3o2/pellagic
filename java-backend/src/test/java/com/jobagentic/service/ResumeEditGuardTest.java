package com.jobagentic.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The guard is the difference between "the model was asked not to invent" and
 * "the model did not invent". Every rejection here has a fallback behind it, so
 * the cost of being strict is a draft, and the cost of being lax is a resume
 * that claims work its owner never did.
 */
class ResumeEditGuardTest {

    private static final String RESUME = """
        PRIYA RAMAN
        priya.raman@example.com | github.com/priyaraman

        EXPERIENCE
        Machine Learning Engineer, Lumen Labs, 2021 - 2025
        - Trained a PyTorch model to rank candidate listings for a marketplace search page.
        - Wrote the training pipeline in Python and stored features in SQL tables.
        - Packaged the inference service as a Docker image the platform team deployed.
        - Ran weekly A/B tests on the ranking model and reported the lift to product.

        SKILLS
        Python, PyTorch, SQL, Docker

        EDUCATION
        MSc Computer Science
        """;

    @Test
    @DisplayName("an insertion-only draft passes, brackets and all")
    void insertOnlyDraftPasses() {
        String draft = RESUME.replace(
            "- Packaged the inference service as a Docker image the platform team deployed.",
            "- Packaged the inference service as a Docker image [and deployed it to Kubernetes] "
                + "the platform team deployed.");

        assertThat(ResumeEditGuard.violations(RESUME, draft)).isEmpty();
    }

    @Test
    @DisplayName("a bullet made only of bracketed additions is still an addition, not a claim")
    void fullyBracketedBulletIsAllowed() {
        String draft = RESUME.replace(
            "Python, PyTorch, SQL, Docker",
            "Python, PyTorch, SQL, Docker\n- [Kubernetes], [Terraform]");

        assertThat(ResumeEditGuard.violations(RESUME, draft)).isEmpty();
    }

    @Test
    @DisplayName("short skills are checked too, not just words of four characters or more")
    void unmarkedShortSkillIsRejected() {
        String draft = RESUME.replace(
            "Python, PyTorch, SQL, Docker",
            "Python, PyTorch, SQL, Docker, AWS");

        assertThat(ResumeEditGuard.violations(RESUME, draft))
            .anySatisfy(problem -> assertThat(problem).contains("aws"));
    }

    @Test
    @DisplayName("a bracketed short skill is an allowed, marked addition")
    void bracketedShortSkillIsAllowed() {
        String draft = RESUME.replace(
            "Python, PyTorch, SQL, Docker",
            "Python, PyTorch, SQL, Docker, [AWS]");

        assertThat(ResumeEditGuard.violations(RESUME, draft)).isEmpty();
    }

    @Test
    @DisplayName("the real failure: skills bracketed, the invented work around them left unmarked")
    void unmarkedInventionIsRejected() {
        // Taken from what the Groq model actually returned for this resume and
        // an ML posting. It bracketed the skill names and left "Helm charts",
        // "infrastructure", "provisioned" and a dropped clause outside them.
        String draft = RESUME.replace(
            "- Packaged the inference service as a Docker image the platform team deployed.",
            "- Packaged the inference service as a Docker image; deployed the service on a Kubernetes "
                + "[Kubernetes] cluster using Helm charts, with infrastructure provisioned via "
                + "Terraform [Terraform].");

        List<String> problems = ResumeEditGuard.violations(RESUME, draft);

        assertThat(problems).isNotEmpty();
        assertThat(problems.get(0)).contains("outside any brackets");
        assertThat(problems.get(0)).contains("helm");
    }

    @Test
    @DisplayName("rewriting a line in the model's own words is rejected even when it adds nothing")
    void rewritingIsRejected() {
        String draft = RESUME.replace(
            "- Wrote the training pipeline in Python and stored features in SQL tables.",
            "- Developed and maintained modular training pipelines in Python, storing engineered "
                + "features in SQL tables.");

        assertThat(ResumeEditGuard.violations(RESUME, draft))
            .anySatisfy(problem -> assertThat(problem).contains("outside any brackets"));
    }

    @Test
    @DisplayName("losing a line the resume had is a failure too")
    void droppedContentIsRejected() {
        String draft = RESUME.replace(
            "- Ran weekly A/B tests on the ranking model and reported the lift to product.\n",
            "");

        assertThat(ResumeEditGuard.violations(RESUME, draft))
            .anySatisfy(problem -> assertThat(problem).contains("dropped"));
    }

    @Test
    @DisplayName("an unbalanced bracket is refused rather than rendered")
    void unbalancedBracketsAreRejected() {
        String draft = RESUME.replace("Docker image", "Docker image [and Kubernetes");

        assertThat(ResumeEditGuard.violations(RESUME, draft))
            .anySatisfy(problem -> assertThat(problem).contains("brackets do not balance"));
    }

    @Test
    @DisplayName("casing, punctuation, dash style and word order are not changes of substance")
    void cosmeticDifferencesPass() {
        String original = """
            EXPERIENCE
            Senior Engineer, Acme \u2014 2019\u2013Present
            - Built ranking services in Python at scale.
            """;
        String draft = """
            experience
            Senior Engineer, Acme - 2019-Present
            - Built ranking services at scale in Python.
            """;

        assertThat(ResumeEditGuard.violations(original, draft)).isEmpty();
    }

    @Test
    @DisplayName("a bare provider failure is not shown as a resume")
    void emptyDraftIsRejected() {
        assertThat(ResumeEditGuard.violations(RESUME, ""))
            .anySatisfy(problem -> assertThat(problem).contains("nothing usable"));
        assertThat(ResumeEditGuard.violations(RESUME, null))
            .anySatisfy(problem -> assertThat(problem).contains("nothing usable"));
    }

    @Test
    @DisplayName("markdown is stripped: a resume is plain text")
    void markdownIsStripped() {
        String raw = """
            **PRIYA RAMAN**\u0020\u0020
            > priya.raman@example.com

            ### EXPERIENCE

            ---

            - Trained a `PyTorch` model.
            """;

        String clean = ResumeEditGuard.sanitize(raw);

        assertThat(clean)
            .doesNotContain("**")
            .doesNotContain("###")
            .doesNotContain("`")
            .doesNotContain(">")
            .doesNotContain("---")
            .contains("PRIYA RAMAN")
            .contains("EXPERIENCE")
            .contains("Trained a PyTorch model.");
    }

    @Test
    @DisplayName("a code fence and a chat opener are not part of the resume")
    void fenceAndPreambleAreRemoved() {
        String raw = """
            Sure! Here is the edited resume:

            ```
            PRIYA RAMAN
            - Trained a PyTorch model.
            ```
            """;

        assertThat(ResumeEditGuard.sanitize(raw))
            .isEqualTo("PRIYA RAMAN\n- Trained a PyTorch model.");
    }

    @Test
    @DisplayName("a resume that opens with its own name is left alone")
    void ownNameIsNotMistakenForAPreamble() {
        String clean = ResumeEditGuard.sanitize("PRIYA RAMAN\n- Trained a model.");

        assertThat(clean).isEqualTo("PRIYA RAMAN\n- Trained a model.");
    }
}
