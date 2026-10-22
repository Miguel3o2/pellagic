package com.jobagentic.service;

import com.jobagentic.dto.ResumeEditResult;
import com.jobagentic.model.JobPosting;
import com.jobagentic.model.ResumeChange;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResumeEditorServiceTest {

    private final EvaluationService evaluationService = new EvaluationService();
    private final ResumeEditorService editor = new ResumeEditorService(evaluationService);

    private JobPosting job(String title, String domain, String description) {
        return JobPosting.builder()
            .id("test-role")
            .company("Test Co")
            .title(title)
            .seniority("Senior")
            .domain(domain)
            .description(description)
            .build();
    }

    private List<String> changeTypes(ResumeEditResult result) {
        return result.getChanges().stream().map(ResumeChange::getType).collect(Collectors.toList());
    }

    private String resume(String skillsLine, String... bullets) {
        StringBuilder sb = new StringBuilder();
        sb.append("Alex Doe\n");
        sb.append("alex@example.com  ·  Remote\n\n");
        sb.append("SUMMARY\n");
        sb.append("Engineer with 6 years shipping production systems.\n\n");
        sb.append("EXPERIENCE\n");
        sb.append("Senior Engineer, Acme — 2019–Present\n");
        for (String bullet : bullets) {
            sb.append("• ").append(bullet).append("\n");
        }
        sb.append("\nSKILLS\n");
        sb.append(skillsLine).append("\n");
        return sb.toString();
    }

    @Test
    void rewritesSynonymsToThePostingsExactWording() {
        JobPosting posting = job("ML Engineer", "Search", "We need scikit-learn, Kubernetes and Go for ranking work.");
        // Resume says "sklearn" and "k8s" instead of the posting's terms.
        String text = resume("sklearn, k8s, Python, Go",
            "Built ranking services in Python that scaled to millions of requests.");

        ResumeEditResult result = editor.autoEdit(text, "alex.txt", posting);

        assertTrue(result.isNeedsEditing());
        assertEquals("edited", result.getVerdict());
        assertTrue(result.getEditedResume().contains("[scikit-learn]"), result.getEditedResume());
        assertTrue(result.getEditedResume().contains("[Kubernetes]"), result.getEditedResume());
        assertFalse(result.getCleanResume().contains("sklearn"));
        assertFalse(result.getCleanResume().contains("k8s"));
        assertTrue(changeTypes(result).contains("canonicalize"));
        assertTrue(result.getCoverageAfter() >= result.getCoverageBefore());
    }

    @Test
    void refusesToInsertSkillsTheResumeDoesNotEvidence() {
        JobPosting posting = job("Credit Risk Lead", "Fintech", "Requires 8 years in credit risk and HIPAA regulated work.");
        String text = resume("Python, SQL, ranking",
            "Built credit risk models in Python for a regulated lender.");

        ResumeEditResult result = editor.autoEdit(text, "alex.txt", posting);

        // HIPAA is required but nowhere in the resume, so it must never be inserted.
        assertTrue(result.getUnresolvedTerms().contains("hipaa"), result.getUnresolvedTerms().toString());
        assertFalse(result.getCleanResume().toLowerCase().contains("hipaa"));

        // The gap report must link the missing skill to the posting line that asks for it.
        assertTrue(result.getGaps().stream().anyMatch(gap -> "hipaa".equals(gap.getTerm())
            && gap.getRequirement().toLowerCase().contains("hipaa")
            && !gap.getSuggestion().isBlank()));
    }

    @Test
    void surfacesRequirementMatchingBulletsFirst() {
        JobPosting posting = job("Ranking Engineer", "Search",
            "You will own two-tower retrieval and ranking models, offline NDCG evaluation.");
        String text = resume("Python",
            "Organised the quarterly team offsite and ran the book club.",
            "Owned ranking models and cut NDCG latency across the retrieval path.");

        ResumeEditResult result = editor.autoEdit(text, "alex.txt", posting);

        String clean = result.getCleanResume();
        int rankingPos = clean.indexOf("Owned ranking models");
        int offsitePos = clean.indexOf("Organised the quarterly team offsite");
        assertTrue(rankingPos >= 0 && offsitePos >= 0, clean);
        assertTrue(rankingPos < offsitePos, "requirement-matching bullet should come first");
        assertTrue(changeTypes(result).contains("reorder"));
    }

    @Test
    void surfacesAliasMatchedSkillsUnderThePostingsExactTerm() {
        // Job searches for "AWS". The resume only ever says "SageMaker" (an AWS product),
        // so the skill is evidenced but never spelled the way the posting spells it.
        JobPosting posting = job("ML Platform Engineer", "Infrastructure", "Own AWS deployments for the platform.");
        String text = resume("Python, Docker",
            "Deployed training and serving jobs on SageMaker with blue/green rollouts.");

        ResumeEditResult result = editor.autoEdit(text, "alex.txt", posting);

        assertTrue(changeTypes(result).contains("add-term"), changeTypes(result).toString());
        assertTrue(result.getCleanResume().contains("AWS"), result.getCleanResume());
        assertEquals(0, result.getCoverageBefore());
        assertEquals(1, result.getCoverageAfter());
        assertTrue(result.getCoverageAfter() > result.getCoverageBefore());
    }

    @Test
    void reportsNoEditNeededWhenTheResumeAlreadyMatches() {
        JobPosting posting = job("Python Engineer", "Backend", "Strong Python and Docker required.");
        String text = resume("Python, Docker",
            "Shipped production Python services in Docker on a weekly cadence.");

        ResumeEditResult result = editor.autoEdit(text, "alex.txt", posting);

        assertFalse(result.isNeedsEditing());
        assertEquals("no-edits-needed", result.getVerdict());
        assertEquals(text, result.getCleanResume());
        assertTrue(result.getChanges().isEmpty());
    }
}
