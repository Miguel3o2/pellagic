package com.jobagentic.service;

import com.jobagentic.dto.EvaluationRequest;
import com.jobagentic.model.*;
import com.jobagentic.util.EvaluationUtils;
import com.jobagentic.util.SkillDefinition;
import com.jobagentic.util.SkillsConstants;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class EvaluationService {

    private static final Pattern YEAR_PATTERN = Pattern.compile("(20\\d{2}|19\\d{2})");
    private static final Pattern BULLET_PATTERN = Pattern.compile("^\\s*[•\\-\\*].*", Pattern.MULTILINE);

    private Verdict determineVerdict(int score) {
        String verdict = EvaluationUtils.verdictFor(score);
        switch (verdict) {
            case "strong": return Verdict.STRONG;
            case "good": return Verdict.GOOD;
            case "fair": return Verdict.FAIR;
            default: return Verdict.WEAK;
        }
    }

    public EvaluationReport evaluateResume(EvaluationRequest input) {
        String resume = EvaluationUtils.normalize(input.getResumeText());
        JobPosting job = input.getJob();
        String jd = EvaluationUtils.normalize(
            safe(job.getDescription()) + " " +
            safe(job.getTitle()) + " " +
            safe(job.getDomain())
        );

        List<SkillDefinition> required = SkillsConstants.SKILLS.stream()
            .filter(skill -> {
                Map<String, Object> result = EvaluationUtils.findSkill(jd, skill);
                return result.get("status").equals(KeywordStatus.MATCHED);
            })
            .collect(Collectors.toList());

        List<KeywordHit> keywords = required.stream()
            .map(skill -> {
                Map<String, Object> hit = EvaluationUtils.findSkill(resume, skill);
                return KeywordHit.builder()
                    .term(skill.getTerm())
                    .family(skill.getFamily())
                    .status((KeywordStatus) hit.get("status"))
                    .evidence((String) hit.get("evidence"))
                    .build();
            })
            .collect(Collectors.toList());

        int resumeYears = EvaluationUtils.yearsMentioned(input.getResumeText()) != null ?
            EvaluationUtils.yearsMentioned(input.getResumeText()) : 0;
        int jobYears = EvaluationUtils.yearsMentioned(safe(job.getDescription())) != null ?
            EvaluationUtils.yearsMentioned(safe(job.getDescription())) : 5;

        double yearRatio = resumeYears >= jobYears ? 1.0 : (double) resumeYears / Math.max(jobYears, 1);
        int experience = EvaluationUtils.clamp(
            40 + yearRatio * 50 + (EvaluationUtils.containsTerm(resume, "production") ? 6 : 0),
            32, 96
        );

        int seniorityGap = EvaluationUtils.resumeSeniority(input.getResumeText()) -
                          EvaluationUtils.jobSeniority(job.getSeniority());
        int seniority = EvaluationUtils.clamp(70 + seniorityGap * 8, 32, 96);

        String domainText = safe(job.getDomain());
        String[] domainNeedles = domainText.toLowerCase().split("[/,]| and ");
        long domainHits = Arrays.stream(domainNeedles)
            .filter(d -> !d.trim().isEmpty())
            .filter(d -> EvaluationUtils.containsTerm(resume, d.trim().split(" ")[0]))
            .count();

        boolean extraDomain =
            (domainText.toLowerCase().contains("health") &&
             (EvaluationUtils.containsTerm(resume, "clinical") || EvaluationUtils.containsTerm(resume, "health"))) ||
            (domainText.toLowerCase().contains("search") && EvaluationUtils.containsTerm(resume, "search")) ||
            (domainText.toLowerCase().contains("risk") && EvaluationUtils.containsTerm(resume, "risk")) ||
            (domainText.toLowerCase().contains("logistics") && EvaluationUtils.containsTerm(resume, "warehouse"));

        int domain = EvaluationUtils.clamp((int) (48 + domainHits * 12 + (extraDomain ? 18 : 0)), 32, 96);

        int skills = EvaluationUtils.coverageScore(
            keywords.stream().map(k -> {
                Map<String, Object> map = new HashMap<>();
                map.put("term", k.getTerm());
                map.put("status", k.getStatus());
                return map;
            }).collect(Collectors.toList()),
            Arrays.asList("skills", "method")
        );

        int stack = EvaluationUtils.coverageScore(
            keywords.stream().map(k -> {
                Map<String, Object> map = new HashMap<>();
                map.put("term", k.getTerm());
                map.put("status", k.getStatus());
                return map;
            }).collect(Collectors.toList()),
            Arrays.asList("stack")
        );

        List<AxisScore> axes = Arrays.asList(
            AxisScore.builder()
                .key(AxisKey.SKILLS)
                .label("Skills overlap")
                .score(skills)
                .weight(0.35)
                .rationale(skills >= 80 ?
                    "Core problem skills in the posting are evidenced on the resume, not just listed." :
                    "Several role-defining skills are thin or absent. Do not invent them—pull real work forward or skip the role.")
                .build(),
            AxisScore.builder()
                .key(AxisKey.EXPERIENCE)
                .label("Experience depth")
                .score(experience)
                .weight(0.25)
                .rationale(resumeYears > 0 ?
                    String.format("Resume signals ~%d years vs a posting that asks for ~%d+. Tenure is a proxy, not a substitute for shipped systems.",
                        resumeYears, jobYears) :
                    "Tenure is hard to parse. Add explicit dates and years on the resume if they are true.")
                .build(),
            AxisScore.builder()
                .key(AxisKey.STACK)
                .label("Tooling / stack")
                .score(stack)
                .weight(0.2)
                .rationale(stack >= 75 ?
                    "Enough of the requested stack is present to pass a first technical screen." :
                    "Stack mismatch is the cheapest honest fix: name the tools you actually used, with context.")
                .build(),
            AxisScore.builder()
                .key(AxisKey.SENIORITY)
                .label("Seniority fit")
                .score(seniority)
                .weight(0.1)
                .rationale(seniorityGap >= 0 ?
                    "Title trajectory meets or exceeds the posting. Staff/lead claims still need scope evidence." :
                    "The posting sits above the latest title on the resume. Scope of ownership matters more than the word Staff.")
                .build(),
            AxisScore.builder()
                .key(AxisKey.DOMAIN)
                .label("Domain / industry")
                .score(domain)
                .weight(0.1)
                .rationale(domain >= 70 ?
                    "Industry language on the resume will help a recruiter map you quickly." :
                    "Domain transfer is possible, but the posting will filter for in-industry vocabulary unless you translate your work.")
                .build()
        );

        double overall = axes.stream()
            .mapToDouble(axis -> axis.getScore() * axis.getWeight())
            .sum();
        int overallScore = EvaluationUtils.clamp(overall, 32, 96);

        int wordCount = input.getResumeText().trim().split("\\s+").length;
        int confidence = EvaluationUtils.clamp(
            55 + Math.min(wordCount / 12.0, 25) + (keywords.size() > 6 ? 8 : 0),
            40, 92
        );

        List<String> requirements = Arrays.stream(safe(job.getDescription()).split("\n"))
            .map(line -> line.replaceFirst("^[•\\-\\*]\\s*", "").trim())
            .filter(line -> line.length() > 28 && line.matches(".*[a-z].*"))
            .limit(6)
            .collect(Collectors.toList());

        List<EvidenceRow> evidence = requirements.stream()
            .map(requirement -> {
                String[] tokens = requirement.toLowerCase()
                    .split("[^a-z0-9+/#]+");
                List<String> significantTokens = Arrays.stream(tokens)
                    .filter(t -> t.length() > 4)
                    .collect(Collectors.toList());

                String quote = Arrays.stream(input.getResumeText().split("\n"))
                    .map(String::trim)
                    .filter(line -> significantTokens.stream()
                        .filter(t -> line.toLowerCase().contains(t))
                        .count() >= 2)
                    .findFirst()
                    .orElse(null);

                String strength = quote != null ?
                    (significantTokens.size() >= 3 ? "strong" : "weak") : "none";

                return EvidenceRow.builder()
                    .requirement(requirement)
                    .quote(quote)
                    .strength(strength)
                    .build();
            })
            .collect(Collectors.toList());

        boolean hasEmail = EvaluationUtils.containsEmail(input.getResumeText());
        boolean hasSections = input.getResumeText().toLowerCase().contains("experience") ||
                              input.getResumeText().toLowerCase().contains("skills") ||
                              input.getResumeText().toLowerCase().contains("education");
        boolean hasDates = YEAR_PATTERN.matcher(input.getResumeText()).find();
        boolean hasBullets = BULLET_PATTERN.matcher(input.getResumeText()).find();
        boolean tooFancy = input.getResumeText().contains("|||") ||
                          input.getResumeText().toLowerCase().contains("lorem ipsum");

        List<AtsCheck> ats = Arrays.asList(
            AtsCheck.builder()
                .label("Parseable contact")
                .pass(hasEmail)
                .detail(hasEmail ?
                    "Email is plain text—ATS can route you." :
                    "Add a plain-text email. Icons and text boxes drop out of parsers.")
                .build(),
            AtsCheck.builder()
                .label("Canonical sections")
                .pass(hasSections)
                .detail(hasSections ?
                    "Experience / skills / education headings are present." :
                    "Use standard headings. Creative labels (\u201cWhere I\u2019ve been\u201d) get dropped.")
                .build(),
            AtsCheck.builder()
                .label("Dated history")
                .pass(hasDates)
                .detail(hasDates ?
                    "Year tokens are present for tenure inference." :
                    "Add start/end years. Models (and recruiters) need them.")
                .build(),
            AtsCheck.builder()
                .label("Line-level achievements")
                .pass(hasBullets)
                .detail(hasBullets ?
                    "Bullet structure is ATS-safe." :
                    "Break paragraphs into bullets with verbs and numbers.")
                .build(),
            AtsCheck.builder()
                .label("Layout risk")
                .pass(!tooFancy)
                .detail(tooFancy ?
                    "Multi-column or placeholder artifacts will scramble parse order." :
                    "No obvious multi-column wreckage in the pasted text.")
                .build()
        );

        List<KeywordHit> missing = keywords.stream()
            .filter(k -> k.getStatus() == KeywordStatus.MISSING)
            .limit(4)
            .collect(Collectors.toList());

        List<ActionItem> actions = new ArrayList<>();
        if (!missing.isEmpty()) {
            String missingTerms = missing.stream()
                .map(KeywordHit::getTerm)
                .collect(Collectors.joining(", "));
            actions.add(ActionItem.builder()
                .title("Surface " + missingTerms + " only if true")
                .body("If you used these tools, name them next to the system they served. If you did not, leave them off. Keyword stuffing is detectable and unethical.")
                .impact("high")
                .build());
        } else {
            actions.add(ActionItem.builder()
                .title("Lead with the ranking/search artifacts")
                .body("The posting cares about metrics and serving constraints. Move NDCG, latency, and evaluation design above generic \u201cbuilt models.\u201d")
                .impact("high")
                .build());
        }

        actions.add(ActionItem.builder()
            .title("Quantify the on-call / production contract")
            .body("Staff postings filter for people who have owned failure. One bullet on incidents, SLOs, or rollback beats three bullets on architectures.")
            .impact("high")
            .build());

        actions.add(ActionItem.builder()
            .title("Translate domain language")
            .body(extraDomain ?
                "You already have domain vocabulary. Keep it; do not dilute it with generic AI adjectives." :
                "Map your work onto " + domainText + " terms without fabricating industry years.")
            .impact("med")
            .build());

        List<String> notes = Arrays.asList(
            "This backend run is a lexical + ontology overlap model with simple seniority/tenure heuristics. It is a stand-in for the later retrieval + cross-encoder stack.",
            "A high score means the document is recoverable against this posting. It is not a hiring recommendation and it cannot see unpublished work.",
            "Never add skills you cannot defend in a screen. The backend should refuse to \u201coptimize\u201d toward fabrication."
        );

        return EvaluationReport.builder()
            .id((job.getId() == null ? "role" : job.getId()) + "-" + System.currentTimeMillis())
            .createdAt(java.time.Instant.now().toString())
            .job(job)
            .resumeName(input.getResumeName())
            .overall(overallScore)
            .confidence(confidence)
            .verdict(determineVerdict(overallScore))
            .axes(axes)
            .keywords(keywords)
            .evidence(evidence)
            .ats(ats)
            .actions(actions)
            .notes(notes)
            .build();
    }

    /** A missing optional field is empty text, not a null pointer. */
    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
