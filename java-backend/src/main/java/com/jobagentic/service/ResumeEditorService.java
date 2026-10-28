package com.jobagentic.service;

import com.jobagentic.dto.EvaluationRequest;
import com.jobagentic.dto.ResumeEditResult;
import com.jobagentic.model.EvaluationReport;
import com.jobagentic.model.EvidenceRow;
import com.jobagentic.model.GapItem;
import com.jobagentic.model.JobPosting;
import com.jobagentic.model.KeywordHit;
import com.jobagentic.model.KeywordStatus;
import com.jobagentic.model.ResumeChange;
import com.jobagentic.util.EvaluationUtils;
import com.jobagentic.util.SkillDefinition;
import com.jobagentic.util.SkillsConstants;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Deterministic, local resume editor: it rewrites only what the resume already evidences and
 * refuses to invent experience. Every edit is reported, in a review view and a clean view.
 */
@Service
public class ResumeEditorService {

    private final EvaluationService evaluationService;

    public ResumeEditorService(EvaluationService evaluationService) {
        this.evaluationService = evaluationService;
    }

    private static final Map<String, String> DISPLAY_NAMES = Map.ofEntries(
        Map.entry("python", "Python"),
        Map.entry("pytorch", "PyTorch"),
        Map.entry("tensorflow", "TensorFlow"),
        Map.entry("scikit-learn", "scikit-learn"),
        Map.entry("lightgbm", "LightGBM"),
        Map.entry("xgboost", "XGBoost"),
        Map.entry("spark", "Spark"),
        Map.entry("sql", "SQL"),
        Map.entry("aws", "AWS"),
        Map.entry("gcp", "GCP"),
        Map.entry("docker", "Docker"),
        Map.entry("kubernetes", "Kubernetes"),
        Map.entry("fastapi", "FastAPI"),
        Map.entry("mlflow", "MLflow"),
        Map.entry("terraform", "Terraform"),
        Map.entry("nlp", "NLP"),
        Map.entry("llm", "LLM"),
        Map.entry("rag", "RAG"),
        Map.entry("a/b testing", "A/B testing"),
        Map.entry("mlops", "MLOps"),
        Map.entry("hipaa", "HIPAA"),
        Map.entry("typescript", "TypeScript"),
        Map.entry("go", "Go")
    );

    /** True synonyms only. Sibling products (TensorFlow/PyTorch) are withheld: swapping them is fabrication. */
    private static final Map<String, String> SYNONYMS = Map.ofEntries(
        Map.entry("python3", "python"),
        Map.entry("sklearn", "scikit-learn"),
        Map.entry("scikit learn", "scikit-learn"),
        Map.entry("k8s", "kubernetes"),
        Map.entry("pyspark", "spark"),
        Map.entry("apache spark", "spark"),
        Map.entry("golang", "go"),
        Map.entry("torch", "pytorch"),
        Map.entry("ab test", "a/b testing"),
        Map.entry("a/b tests", "a/b testing")
    );

    private static final List<String> SKILLS_KEYS = List.of(
        "skills", "technical skills", "core skills", "key skills",
        "professional skills", "skills & tools", "skills and tools"
    );

    private static final List<String> EXPERIENCE_KEYS = List.of(
        "experience", "work experience", "professional experience", "employment", "employment history"
    );

    private static final List<String> EDUCATION_KEYS = List.of("education", "academics");

    private static final List<String> ALL_SECTION_KEYS = List.of(
        "skills", "technical skills", "core skills", "key skills", "professional skills",
        "experience", "work experience", "professional experience", "employment",
        "education", "summary", "profile", "objective", "projects", "project",
        "certifications", "certification", "awards", "award", "publications", "publication",
        "contact", "interests", "activities", "languages"
    );

    private static final Pattern BULLET = Pattern.compile("^\\s*[•\\-\\*=]\\s+.*");

    public ResumeEditResult autoEdit(String resumeText, String resumeName, JobPosting job) {
        EvaluationReport before = evaluate(resumeText, resumeName, job);

        List<String> required = before.getKeywords().stream().map(KeywordHit::getTerm).toList();
        List<String> matched = termsWith(before, KeywordStatus.MATCHED);
        List<String> missing = termsWith(before, KeywordStatus.MISSING);
        List<String> partial = termsWith(before, KeywordStatus.PARTIAL);
        boolean atsFlags = before.getAts().stream().anyMatch(check -> !check.isPass());
        boolean needsEditing = !missing.isEmpty() || !partial.isEmpty() || atsFlags;

        List<ResumeChange> changes = new ArrayList<>();
        List<Line> lines = toLines(resumeText);
        repairLayout(lines, changes);
        canonicalizeSynonyms(lines, changes);
        alignKeywords(lines, matched, changes);
        surfaceEvidence(lines, before, changes);

        String editedResume = join(lines, true);
        String cleanResume = join(lines, false);
        EvaluationReport after = evaluate(cleanResume, resumeName, job);

        List<String> unresolved = new ArrayList<>(termsWith(after, KeywordStatus.MISSING));
        unresolved.addAll(termsWith(after, KeywordStatus.PARTIAL));

        String verdict;
        String reason;
        if (!needsEditing) {
            verdict = "no-edits-needed";
            reason = "Every required skill is already evidenced with the posting's own wording, and the ATS checks pass.";
        } else if (!changes.isEmpty()) {
            verdict = "edited";
            reason = buildReason(matched.size(), missing.size(), partial.size(), atsFlags, changes);
        } else {
            verdict = "manual-only";
            reason = "The resume lacks required skills it does not evidence. The editor will not insert them.";
        }

        return ResumeEditResult.builder()
            .resumeName(resumeName)
            .needsEditing(needsEditing)
            .verdict(verdict)
            .reason(reason)
            .editedResume(editedResume)
            .cleanResume(cleanResume)
            .changes(changes)
            .beforeOverall(before.getOverall())
            .afterOverall(after.getOverall())
            .improvement(after.getOverall() - before.getOverall())
            .coverageBefore(exactCoverage(required, resumeText))
            .coverageAfter(exactCoverage(required, cleanResume))
            .coverageTotal(required.size())
            .unresolvedTerms(unresolved)
            .gaps(buildGaps(before, unresolved))
            .notes(List.of(
                "The editor only rewrites what your resume already evidences; it will not add a skill you cannot defend in a screen.",
                "Exact-term coverage counts required skills spelled the way the posting spells them.",
                "Review every [bracketed] change before you send the resume anywhere."
            ))
            .build();
    }

    private EvaluationReport evaluate(String text, String name, JobPosting job) {
        return evaluationService.evaluateResume(EvaluationRequest.builder()
            .resumeText(text)
            .resumeName(name)
            .job(job)
            .build());
    }

    private void repairLayout(List<Line> lines, List<ResumeChange> changes) {
        for (int i = lines.size() - 1; i >= 0; i--) {
            String clean = lines.get(i).clean;
            if (clean.toLowerCase().contains("lorem ipsum")) {
                changes.add(change("ats-fix", "Removed placeholder text.", truncate(clean), ""));
                lines.remove(i);
            } else if (clean.contains("|||")) {
                List<Line> replacement = new ArrayList<>();
                for (String part : clean.split("\\|{3,}")) {
                    String trimmed = part.trim();
                    if (!trimmed.isEmpty()) {
                        replacement.add(new Line(trimmed, trimmed));
                    }
                }
                if (!replacement.isEmpty()) {
                    lines.remove(i);
                    lines.addAll(i, replacement);
                    changes.add(change("ats-fix", "Split a column artifact into one column.", truncate(clean), ""));
                }
            }
        }
    }

    private void canonicalizeSynonyms(List<Line> lines, List<ResumeChange> changes) {
        for (Line line : lines) {
            for (Map.Entry<String, String> entry : SYNONYMS.entrySet()) {
                Pattern pattern = Pattern.compile("(?i)\\b" + Pattern.quote(entry.getKey()) + "\\b");
                if (!pattern.matcher(line.clean).find()) {
                    continue;
                }
                String display = display(entry.getValue());
                line.clean = pattern.matcher(line.clean).replaceAll(Matcher.quoteReplacement(display));
                line.marked = pattern.matcher(line.marked).replaceAll(Matcher.quoteReplacement("[" + display + "]"));
                changes.add(change("canonicalize",
                    "Rewrote \"" + entry.getKey() + "\" as \"" + display + "\".", entry.getKey(), display));
            }
        }
    }

    private void alignKeywords(List<Line> lines, List<String> matched, List<ResumeChange> changes) {
        String whole = EvaluationUtils.normalize(join(lines, false));
        List<String> displays = matched.stream()
            .filter(term -> !EvaluationUtils.containsTerm(whole, term))
            .map(this::display)
            .toList();
        if (displays.isEmpty()) {
            return;
        }

        String suffixClean = String.join(", ", displays);
        String suffixMarked = displays.stream().map(d -> "[" + d + "]").collect(Collectors.joining(", "));

        int skillsIdx = findSection(lines, SKILLS_KEYS);
        if (skillsIdx >= 0) {
            int end = nextSection(lines, skillsIdx);
            int target = skillsIdx;
            for (int i = skillsIdx + 1; i < end; i++) {
                if (!lines.get(i).clean.isBlank()) {
                    target = i;
                }
            }
            if (target == skillsIdx) {
                lines.add(skillsIdx + 1, new Line("", ""));
                target = skillsIdx + 1;
            }
            Line line = lines.get(target);
            line.clean = line.clean + ", " + suffixClean;
            line.marked = line.marked + ", " + suffixMarked;
        } else {
            int insertAt = findSection(lines, EDUCATION_KEYS);
            lines.addAll(insertAt >= 0 ? insertAt : lines.size(), List.of(
                new Line("SKILLS", "SKILLS"),
                new Line(suffixClean, suffixMarked),
                new Line("", "")
            ));
            changes.add(change("ats-fix", "Added a standard SKILLS section.", "", "SKILLS"));
        }

        for (String display : displays) {
            changes.add(change("add-term",
                "Surfaced " + display + " using the posting's exact wording.", "(not spelled this way)", display));
        }
    }

    private void surfaceEvidence(List<Line> lines, EvaluationReport before, List<ResumeChange> changes) {
        int expIdx = findSection(lines, EXPERIENCE_KEYS);
        if (expIdx < 0) {
            return;
        }
        int end = nextSection(lines, expIdx);
        Set<String> terms = before.getKeywords().stream()
            .map(KeywordHit::getTerm)
            .collect(Collectors.toCollection(HashSet::new));

        int i = expIdx + 1;
        while (i < end) {
            if (!isBullet(lines.get(i).clean)) {
                i++;
                continue;
            }
            int j = i;
            while (j < end && isBullet(lines.get(j).clean)) {
                j++;
            }
            if (j - i >= 2) {
                List<Line> run = new ArrayList<>(lines.subList(i, j));
                List<Line> sorted = new ArrayList<>(run);
                sorted.sort(Comparator.comparingInt(line -> -relevance(line.clean, terms)));
                if (!sameOrder(run, sorted)) {
                    for (int k = 0; k < run.size(); k++) {
                        lines.set(i + k, sorted.get(k));
                    }
                    changes.add(change("reorder",
                        "Moved requirement-matching bullets above unrelated ones.", truncate(run.get(0).clean), ""));
                }
            }
            i = j;
        }
    }

    private List<GapItem> buildGaps(EvaluationReport before, List<String> unresolved) {
        List<GapItem> gaps = new ArrayList<>();
        for (String term : unresolved) {
            boolean partial = statusOf(before, term) == KeywordStatus.PARTIAL;
            gaps.add(GapItem.builder()
                .term(term)
                .status(partial ? "partial" : "missing")
                .requirement(requirementFor(term, before.getEvidence()))
                .suggestion(partial
                    ? "You have adjacent experience but not " + display(term)
                        + " itself. Name it only if you actually shipped it."
                    : "Nothing on the resume evidences " + display(term)
                        + ". Add one bullet beside the system it served if it is true; otherwise leave it off.")
                .build());
        }
        return gaps;
    }

    private List<String> termsWith(EvaluationReport report, KeywordStatus status) {
        return report.getKeywords().stream()
            .filter(hit -> hit.getStatus() == status)
            .map(KeywordHit::getTerm)
            .toList();
    }

    private KeywordStatus statusOf(EvaluationReport report, String term) {
        return report.getKeywords().stream()
            .filter(hit -> hit.getTerm().equals(term))
            .map(KeywordHit::getStatus)
            .findFirst()
            .orElse(KeywordStatus.MISSING);
    }

    private String requirementFor(String term, List<EvidenceRow> evidence) {
        SkillDefinition definition = SkillsConstants.SKILLS.stream()
            .filter(skill -> skill.getTerm().equals(term))
            .findFirst()
            .orElse(null);
        if (definition == null) {
            return "";
        }
        for (EvidenceRow row : evidence) {
            if (EvaluationUtils.findSkill(EvaluationUtils.normalize(row.getRequirement()), definition)
                    .get("status") == KeywordStatus.MATCHED) {
                return row.getRequirement();
            }
        }
        return "";
    }

    private int exactCoverage(List<String> required, String text) {
        String normalized = EvaluationUtils.normalize(text);
        return (int) required.stream().filter(term -> EvaluationUtils.containsTerm(normalized, term)).count();
    }

    private int relevance(String line, Set<String> terms) {
        String normalized = EvaluationUtils.normalize(line);
        return (int) terms.stream().filter(term -> EvaluationUtils.containsTerm(normalized, term)).count();
    }

    private boolean sameOrder(List<Line> a, List<Line> b) {
        for (int i = 0; i < a.size(); i++) {
            if (a.get(i) != b.get(i)) {
                return false;
            }
        }
        return true;
    }

    private String buildReason(int matched, int missing, int partial, boolean atsFlags, List<ResumeChange> changes) {
        List<String> drivers = new ArrayList<>();
        if (missing > 0) {
            drivers.add(missing + (missing == 1 ? " required skill genuinely missing" : " required skills genuinely missing"));
        }
        if (partial > 0) {
            drivers.add(partial + " related-but-not-exact");
        }
        if (atsFlags) {
            drivers.add("ATS parse flags");
        }
        String why = drivers.isEmpty() ? "" : " (" + String.join(", ", drivers) + ")";
        return "Applied " + changes.size() + (changes.size() == 1 ? " safe edit" : " safe edits")
            + " to tighten this resume against the posting" + why
            + ". " + matched + (matched == 1 ? " required skill is" : " required skills are") + " already evidenced.";
    }

    private String display(String term) {
        return DISPLAY_NAMES.getOrDefault(term, term);
    }

    private ResumeChange change(String type, String description, String before, String after) {
        return ResumeChange.builder()
            .type(type)
            .description(description)
            .before(before)
            .after(after)
            .build();
    }

    private String truncate(String value) {
        String trimmed = value == null ? "" : value.trim();
        return trimmed.length() <= 90 ? trimmed : trimmed.substring(0, 87) + "...";
    }

    private boolean isBullet(String line) {
        return BULLET.matcher(line).matches();
    }

    private List<Line> toLines(String text) {
        List<Line> lines = new ArrayList<>();
        for (String raw : text.split("\n", -1)) {
            lines.add(new Line(raw, raw));
        }
        return lines;
    }

    private String join(List<Line> lines, boolean marked) {
        return lines.stream().map(line -> marked ? line.marked : line.clean).collect(Collectors.joining("\n"));
    }

    private boolean matchesHeadingKeyword(String line, List<String> keys) {
        String trimmed = line.trim();
        if (trimmed.isEmpty() || trimmed.length() > 42) {
            return false;
        }
        String lower = trimmed.toLowerCase();
        return keys.stream().anyMatch(key -> lower.equals(key)
            || lower.startsWith(key + ":")
            || lower.startsWith(key + " &")
            || lower.startsWith(key + " and")
            || lower.startsWith(key + " -")
            || lower.startsWith(key + " –"));
    }

    private int findSection(List<Line> lines, List<String> keys) {
        for (int i = 0; i < lines.size(); i++) {
            if (matchesHeadingKeyword(lines.get(i).clean, keys)) {
                return i;
            }
        }
        return -1;
    }

    private int nextSection(List<Line> lines, int from) {
        for (int i = from + 1; i < lines.size(); i++) {
            if (matchesHeadingKeyword(lines.get(i).clean, ALL_SECTION_KEYS)) {
                return i;
            }
        }
        return lines.size();
    }

    private static final class Line {
        private String clean;
        private String marked;

        private Line(String clean, String marked) {
            this.clean = clean;
            this.marked = marked;
        }
    }
}
