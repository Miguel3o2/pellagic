package com.jobagentic.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The scorer's term test is deliberately not a substring test. A resume that
 * mentions "storage" has not mentioned RAG, and one that mentions "research" has
 * not mentioned search. These are the collisions that used to inflate scores.
 */
class EvaluationUtilsTest {

    @Test
    @DisplayName("short skill names do not match inside longer words")
    void shortNamesNeedWordBoundaries() {
        String resume = EvaluationUtils.normalize(
            "Research Engineer, Storage Corp. Worked on algorithms, going from average storage "
                + "to reactive systems. Partnered with philosophy and specs teams; complied with laws.");

        assertThat(EvaluationUtils.containsTerm(resume, "go")).isFalse();
        assertThat(EvaluationUtils.containsTerm(resume, "rag")).isFalse();
        assertThat(EvaluationUtils.containsTerm(resume, "search")).isFalse();
        assertThat(EvaluationUtils.containsTerm(resume, "react")).isFalse();
        assertThat(EvaluationUtils.containsTerm(resume, "ner")).isFalse();
        assertThat(EvaluationUtils.containsTerm(resume, "phi")).isFalse();
        assertThat(EvaluationUtils.containsTerm(resume, "ecs")).isFalse();
        assertThat(EvaluationUtils.containsTerm(resume, "aws")).isFalse();
    }

    @Test
    @DisplayName("whole terms and punctuation-bearing terms still match")
    void wholeTermsStillMatch() {
        String resume = EvaluationUtils.normalize(
            "Built Go services and RAG pipelines. Used scikit-learn, s3 and a/b testing.");

        assertThat(EvaluationUtils.containsTerm(resume, "go")).isTrue();
        assertThat(EvaluationUtils.containsTerm(resume, "rag")).isTrue();
        assertThat(EvaluationUtils.containsTerm(resume, "scikit-learn")).isTrue();
        assertThat(EvaluationUtils.containsTerm(resume, "s3")).isTrue();
        assertThat(EvaluationUtils.containsTerm(resume, "a/b testing")).isTrue();
    }
}
