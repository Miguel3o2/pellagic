package com.jobagentic.service.sourcing;

import com.jobagentic.service.sourcing.RoleFamily.Family;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class RoleFamilyTest {

    private static final String ML_RESUME = """
        Priya Raman
        priya.raman@example.com

        EXPERIENCE
        Staff Machine Learning Engineer, Search
        - Built ranking and retrieval systems with Python and PyTorch.
        - Mentored engineers and reviewed product manager hiring loops.

        SKILLS
        Python, PyTorch, Spark, SQL, AWS, Kubernetes, MLflow
        Skills: Product Management, Machine Learning
        Software: Jira, Figma
        """;

    @Test
    void readsTheTitleLineAndIgnoresHeadingsAndBullets() {
        assertEquals(Set.of(Family.ENGINEERING), RoleFamily.resumeFamilies(ML_RESUME));
    }

    @Test
    void blocksAProductTitleForAnEngineeringResume() {
        String mismatch = RoleFamily.mismatch(ML_RESUME, "Product Manager, Radar");

        assertNotNull(mismatch);
        assertEquals("product", mismatch);
    }

    @Test
    void keepsAdjacentEngineeringTitles() {
        assertNull(RoleFamily.mismatch(ML_RESUME, "Engineering Manager, Sandboxes"));
        assertNull(RoleFamily.mismatch(ML_RESUME, "Staff Machine Learning Engineer"));
    }

    @Test
    void leavesAmbiguousTitlesToTheScore() {
        assertNull(RoleFamily.mismatch(ML_RESUME, "Product Builder, AI Insights"));
        assertNull(RoleFamily.mismatch(ML_RESUME, "Creative Producer"));
        assertNull(RoleFamily.mismatch(ML_RESUME, "Line Cook"));
    }

    @Test
    void aResumeWithBothFamiliesCanMatchEither() {
        String mixed = ML_RESUME + "\nProduct Manager, Search Platform\n";

        assertNull(RoleFamily.mismatch(mixed, "Product Manager, Radar"));
        assertNull(RoleFamily.mismatch(mixed, "Staff ML Engineer"));
    }

    @Test
    void recognisesTheFamiliesThatCausedFalsePositives() {
        assertEquals(Set.of(Family.PRODUCT),
            RoleFamily.familiesIn("Product Manager II - RUM"));
        assertEquals(Set.of(Family.SALES),
            RoleFamily.familiesIn("Manager, Sales Development - LATAM"));
        assertEquals(Set.of(Family.FINANCE),
            RoleFamily.familiesIn("Credit Risk Analyst Commercial Underwriter"));
        assertEquals(Set.of(Family.OPERATIONS),
            RoleFamily.familiesIn("Operations Program Manager, Consumer Support"));
        assertEquals(Set.of(Family.OPERATIONS),
            RoleFamily.familiesIn("Recruiting Coordinator"));
        assertEquals(Set.of(Family.SUPPORT),
            RoleFamily.familiesIn("Product Support Specialist, APAC"));
    }

    @Test
    void blocksRecruitingTitlesForAnEngineeringResume() {
        assertEquals("operations", RoleFamily.mismatch(ML_RESUME, "Recruiting Coordinator"));
    }
}
