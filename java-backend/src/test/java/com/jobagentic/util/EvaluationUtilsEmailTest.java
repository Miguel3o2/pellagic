package com.jobagentic.util;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The email check is a security-relevant line of code, so it gets two kinds of
 * test: that it answers the same as the pattern it replaced, and that it cannot
 * be made to run for minutes on hostile input.
 */
class EvaluationUtilsEmailTest {

    /** The pattern this replaced, kept here only to prove the answers match. */
    private static final Pattern OLD = Pattern.compile(
        "[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}", Pattern.CASE_INSENSITIVE);

    @Test
    void agreesWithThePatternItReplaced() {
        List<String> samples = List.of(
            "alex@example.com",
            "first.last+tag@sub.example.co.uk",
            "no email here",
            "rollup@2x.png is an asset",
            "a@b.c",
            "A@B.CO",
            "hello alex@example.com bye",
            "notan@ddress",
            "notan@@double.com",
            "@leading.com",
            "trailing@",
            "dotted.@example.com",
            "<alex@example.com>",
            "x alex@example.com y",
            "2024@example.com",
            "alex@example.com.",
            "ALEX@EXAMPLE.COM",
            "a-b@example-domain.com",
            "a_b%c+d@example.com",
            "100% pure"
        );

        for (String sample : samples) {
            assertEquals(
                OLD.matcher(sample).find(),
                EvaluationUtils.containsEmail(sample),
                "disagreed on: " + sample);
        }
    }

    @Test
    void findsEmailInOrdinaryResumeText() {
        String resume = "Alex Doe\nalex.doe@example.com\n(555) 123-4567\nEXPERIENCE\n";

        assertTrue(EvaluationUtils.containsEmail(resume));
    }

    @Test
    void handlesNullAndEmpty() {
        assertFalse(EvaluationUtils.containsEmail(null));
        assertFalse(EvaluationUtils.containsEmail(""));
    }

    /**
     * The regression. The old pattern retried from every character, so a run
     * with no {@code @} was quadratic: 100 KB took about 85 seconds, which is a
     * denial of service from a single request. This must finish in well under a
     * second.
     */
    @Test
    void isLinearOnALongRunWithNoAtSign() {
        String hostile = "a".repeat(200_000);

        long start = System.nanoTime();
        assertFalse(EvaluationUtils.containsEmail(hostile));
        long millis = (System.nanoTime() - start) / 1_000_000;

        assertTrue(millis < 2_000,
            "200 KB of text with no @ took " + millis + " ms; the check is not linear");
    }

    /** The same shape that used to be worst for the old pattern. */
    @Test
    void isLinearOnALongRunWithDotsAndDashes() {
        String hostile = "a.a-a.a-a.".repeat(20_000);

        long start = System.nanoTime();
        EvaluationUtils.containsEmail(hostile);
        long millis = (System.nanoTime() - start) / 1_000_000;

        assertTrue(millis < 2_000, "took " + millis + " ms; the check is not linear");
    }

    @Test
    void aMissingSeniorityIsTheMiddleRankNotACrash() {
        // A posting with no seniority field is normal; it used to throw here and
        // turn the whole evaluation into a 500. With nothing to go on the rank
        // stays at the neutral 3 — the same default the method always returned
        // for a label it did not recognise.
        assertEquals(3, EvaluationUtils.jobSeniority(null));
        assertEquals(3, EvaluationUtils.jobSeniority(""));
        assertEquals(3, EvaluationUtils.jobSeniority("Something unrecognised"));
        assertEquals(2, EvaluationUtils.jobSeniority("Mid"));
        assertEquals(5, EvaluationUtils.jobSeniority("Principal"));
    }

    @Test
    void normalizeHandlesNull() {
        assertEquals("  ", EvaluationUtils.normalize(null));
    }
}
