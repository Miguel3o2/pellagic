package com.jobagentic.controller;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.dto.CoverLetterRequest;
import com.jobagentic.dto.CoverLetterResponse;
import com.jobagentic.dto.DocumentRequest;
import com.jobagentic.dto.EditorRecommendation;
import com.jobagentic.dto.EvaluationRequest;
import com.jobagentic.dto.ErrorResponse;
import com.jobagentic.dto.ImprovementSuggestionsRequest;
import com.jobagentic.dto.InterviewPrepRequest;
import com.jobagentic.dto.InterviewPrepResponse;
import com.jobagentic.dto.ResumeEditRequest;
import com.jobagentic.dto.ResumeEditResult;
import com.jobagentic.dto.SuggestionFeedbackRequest;
import com.jobagentic.model.EditorTier;
import com.jobagentic.model.EvaluationReport;
import com.jobagentic.model.JobPosting;
import com.jobagentic.service.AIResumeEditor;
import com.jobagentic.service.CoverLetterService;
import com.jobagentic.service.DOCXGenerator;
import com.jobagentic.service.EvaluationService;
import com.jobagentic.service.FileExtractionService;
import com.jobagentic.service.InterviewPrepService;
import com.jobagentic.service.KeywordEffectivenessService;
import com.jobagentic.service.PDFGenerator;
import com.jobagentic.service.RerankerService;
import com.jobagentic.service.ResumeCorpusStore;
import com.jobagentic.service.ResumeEditGuard;
import com.jobagentic.service.ResumeEditorService;
import com.jobagentic.util.DownloadNames;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api")
public class EvaluationController {

    private static final Logger logger = LoggerFactory.getLogger(EvaluationController.class);

    private final EvaluationService evaluationService;
    private final FileExtractionService fileExtractionService;
    private final AIResumeEditor aiResumeEditor;
    private final ResumeEditorService resumeEditorService;
    private final PDFGenerator pdfGenerator;
    private final DOCXGenerator docxGenerator;
    private final CoverLetterService coverLetterService;
    private final InterviewPrepService interviewPrepService;
    private final RerankerService rerankerService;
    private final ResumeCorpusStore resumeCorpusStore;
    private final KeywordEffectivenessService keywordEffectivenessService;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    @Autowired
    public EvaluationController(EvaluationService evaluationService,
                                FileExtractionService fileExtractionService,
                                AIResumeEditor aiResumeEditor,
                                ResumeEditorService resumeEditorService,
                                PDFGenerator pdfGenerator,
                                DOCXGenerator docxGenerator,
                                CoverLetterService coverLetterService,
                                InterviewPrepService interviewPrepService,
                                RerankerService rerankerService,
                                ResumeCorpusStore resumeCorpusStore,
                                KeywordEffectivenessService keywordEffectivenessService,
                                ObjectMapper objectMapper,
                                Validator validator) {
        this.evaluationService = evaluationService;
        this.fileExtractionService = fileExtractionService;
        this.aiResumeEditor = aiResumeEditor;
        this.resumeEditorService = resumeEditorService;
        this.pdfGenerator = pdfGenerator;
        this.docxGenerator = docxGenerator;
        this.coverLetterService = coverLetterService;
        this.interviewPrepService = interviewPrepService;
        this.rerankerService = rerankerService;
        this.resumeCorpusStore = resumeCorpusStore;
        this.keywordEffectivenessService = keywordEffectivenessService;
        this.objectMapper = objectMapper;
        this.validator = validator;
    }

    @GetMapping("/health")
    public ResponseEntity<?> healthCheck() {
        return ResponseEntity.ok()
            .body(new HealthResponse("ok", java.time.Instant.now().toString()));
    }

    @PostMapping("/evaluate")
    public ResponseEntity<?> evaluateResume(@Valid @RequestBody EvaluationRequest request,
                                            Authentication authentication) {
        try {
            request.setConsentSubjectHash(subjectHash(authentication));
            EvaluationReport report = evaluationService.evaluateResume(request);
            rerankerService.enrich(report, request.getResumeText(), request.getJob());
            if (request.isConsentToTraining()) {
                boolean stored = resumeCorpusStore.store(request, report, "paste");
                report.setConsentToTraining(stored);
                if (stored) {
                    keywordEffectivenessService.refresh();
                }
            }
            return ResponseEntity.ok(report);
        } catch (Exception e) {
            return failure(HttpStatus.INTERNAL_SERVER_ERROR, "Evaluation failed", e);
        }
    }

    @PostMapping("/extract-text")
    public ResponseEntity<?> extractTextFromFile(@RequestParam("resumeFile") MultipartFile resumeFile) {
        try {
            if (resumeFile.isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(ErrorResponse.builder()
                        .error("Resume file is required")
                        .message("No file uploaded")
                        .status(HttpStatus.BAD_REQUEST.value())
                        .build());
            }

            String resumeText = fileExtractionService.extractText(resumeFile);

            Map<String, String> response = new HashMap<>();
            response.put("text", resumeText);

            return ResponseEntity.ok(response);

        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                .body(ErrorResponse.builder()
                    .error("Unsupported file type")
                    .message(e.getMessage())
                    .status(HttpStatus.BAD_REQUEST.value())
                    .build());
        } catch (IOException e) {
            return failure(HttpStatus.INTERNAL_SERVER_ERROR, "File processing error", e);
        } catch (Exception e) {
            return failure(HttpStatus.INTERNAL_SERVER_ERROR, "Text extraction failed", e);
        }
    }

    @PostMapping("/evaluate/file")
    public ResponseEntity<?> evaluateResumeWithFile(
            @RequestParam("resumeFile") MultipartFile resumeFile,
            @RequestParam("resumeName") String resumeName,
            @RequestParam("job") String jobJson,
            @RequestParam(value = "consentToTraining", defaultValue = "false") boolean consentToTraining,
            Authentication authentication) {
        try {
            if (resumeFile.isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(ErrorResponse.builder()
                        .error("Resume file is required")
                        .message("No file uploaded")
                        .status(HttpStatus.BAD_REQUEST.value())
                        .build());
            }

            if (resumeName.isBlank() || resumeName.length() > 255) {
                return ResponseEntity.badRequest()
                    .body(ErrorResponse.builder()
                        .error("Resume name is required")
                        .message("Provide a resume name of at most 255 characters")
                        .status(HttpStatus.BAD_REQUEST.value())
                        .build());
            }

            JobPosting job;
            try {
                job = objectMapper.readValue(jobJson, JobPosting.class);
            } catch (JsonProcessingException e) {
                return ResponseEntity.badRequest()
                    .body(ErrorResponse.builder()
                        .error("Invalid job posting")
                        .message("The job field must be valid JSON for a posting")
                        .status(HttpStatus.BAD_REQUEST.value())
                        .build());
            }
            if (job == null) {
                return ResponseEntity.badRequest()
                    .body(ErrorResponse.builder()
                        .error("Invalid job posting")
                        .message("The job field must contain a posting")
                        .status(HttpStatus.BAD_REQUEST.value())
                        .build());
            }

            Set<ConstraintViolation<JobPosting>> violations = validator.validate(job);
            if (!violations.isEmpty()) {
                StringBuilder detail = new StringBuilder();
                for (ConstraintViolation<JobPosting> violation : violations) {
                    if (detail.length() > 0) {
                        detail.append("; ");
                    }
                    detail.append(violation.getPropertyPath()).append(": ").append(violation.getMessage());
                }
                return ResponseEntity.badRequest()
                    .body(ErrorResponse.builder()
                        .error("Invalid job posting")
                        .message(detail.toString())
                        .status(HttpStatus.BAD_REQUEST.value())
                        .build());
            }

            String resumeText = fileExtractionService.extractText(resumeFile);

            EvaluationRequest request = EvaluationRequest.builder()
                .resumeText(resumeText)
                .resumeName(resumeName)
                .job(job)
                .consentToTraining(consentToTraining)
                .consentSubjectHash(subjectHash(authentication))
                .build();

            EvaluationReport report = evaluationService.evaluateResume(request);
            rerankerService.enrich(report, request.getResumeText(), request.getJob());
            if (request.isConsentToTraining()) {
                boolean stored = resumeCorpusStore.store(request, report, "file");
                report.setConsentToTraining(stored);
                if (stored) {
                    keywordEffectivenessService.refresh();
                }
            }
            return ResponseEntity.ok(report);

        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                .body(ErrorResponse.builder()
                    .error("Unsupported file type")
                    .message(e.getMessage())
                    .status(HttpStatus.BAD_REQUEST.value())
                    .build());
        } catch (IOException e) {
            return failure(HttpStatus.INTERNAL_SERVER_ERROR, "File processing error", e);
        } catch (Exception e) {
            return failure(HttpStatus.INTERNAL_SERVER_ERROR, "Evaluation failed", e);
        }
    }

    @PostMapping("/edit-resume")
    public ResponseEntity<?> editResumeWithAI(@Valid @RequestBody ResumeEditRequest request) {
        try {
            // The gate has three editable outcomes, not two. A term with adjacent
            // evidence but too few samples is an unvalidated suggestion, not a
            // refusal; a term with no adjacent evidence is omitted so the model
            // has nothing to invent around. Verified terms have measured lift.
            Map<String, Candidate> candidates = new LinkedHashMap<>();
            addCandidates(candidates, request.getMissingSkills(), false);
            addCandidates(candidates, request.getPartialSkills(), true);

            List<EditorRecommendation> recommendations = new ArrayList<>();
            Set<String> verified = new LinkedHashSet<>();
            Set<String> suggested = new LinkedHashSet<>();
            Set<String> omitted = new LinkedHashSet<>();

            for (Candidate candidate : candidates.values()) {
                KeywordEffectivenessService.Confidence confidence =
                    keywordEffectivenessService.confidence(candidate.term(), candidate.implicitSupport());
                EditorTier tier = confidence.tier();
                recommendations.add(EditorRecommendation.builder()
                    .keyword(candidate.term())
                    .tier(tier)
                    .label(labelFor(tier, confidence.observedLift()))
                    .reason(confidence.reason())
                    .stats(EditorRecommendation.Stats.builder()
                        .sampleSize(confidence.sampleSize())
                        .observedLift(confidence.observedLift())
                        .matchedSamples(confidence.matchedSamples())
                        .missingSamples(confidence.missingSamples())
                        .minSamples(confidence.minSamples())
                        .minGroup(confidence.minGroup())
                        .minLift(confidence.minLift())
                        .build())
                    .scoreImpact(tier == EditorTier.VERIFIED && confidence.observedLift() != null
                        ? confidence.observedLift() : 0.0)
                    .implicitSupport(candidate.implicitSupport())
                    .build());
                switch (tier) {
                    case VERIFIED -> verified.add(candidate.term());
                    case SUGGESTED -> suggested.add(candidate.term());
                    case OMITTED -> omitted.add(candidate.term());
                    case MATCHED -> {
                        // Matched terms never reach this endpoint: the report
                        // already gives them full credit and the editor has
                        // nothing to add. Kept for an explicit four-state
                        // contract rather than silently treating it as omitted.
                    }
                }
            }

            List<String> editable = new ArrayList<>(verified);
            editable.addAll(suggested);

            Map<String, Object> response = new HashMap<>();
            response.put("originalResume", request.getOriginalResume());
            response.put("recommendations", recommendations);
            response.put("verifiedSkills", List.copyOf(verified));
            response.put("suggestedSkills", List.copyOf(suggested));
            response.put("omittedSkills", List.copyOf(omitted));
            // Backwards-compatible fields: "effective" now means verified, and
            // "skipped" now means omitted. New clients read the tier payload.
            response.put("effectiveSkills", List.copyOf(verified));
            response.put("skippedSkills", List.copyOf(omitted));
            response.put("coldStart", verified.isEmpty() && !suggested.isEmpty());

            if (editable.isEmpty()) {
                String note = omittedNote(candidates, recommendations);
                return ResponseEntity.ok(fallbackToLocalEditor(request, note, response));
            }

            String raw = aiResumeEditor.editResumeWithMissingSkills(
                request.getOriginalResume(),
                List.copyOf(editable),
                request.getJobDescription()
            );

            // The model is asked to add and only to add, marking every addition.
            // Models do not always comply, and an unmarked rewrite is a resume
            // its owner cannot defend in a screen, so the draft is checked here
            // and thrown away rather than shown.
            String draft = ResumeEditGuard.sanitize(raw);
            List<String> violations = ResumeEditGuard.violations(request.getOriginalResume(), draft);

            if (violations.isEmpty()) {
                attachBracketedAdditions(recommendations, draft);
                response.put("editedResume", draft);
                response.put("note", successNote(verified, suggested));
                return ResponseEntity.ok(response);
            }

            logger.warn("Discarded an AI resume draft for {}: {}",
                request.getResumeName(), String.join("; ", violations));
            String note = "The model rewrote parts of the resume without marking them, so its draft "
                + "was discarded: " + String.join("; ", violations)
                + ". What follows is the automatic editor's work, which keeps what your resume "
                + "already evidences and reports the rest as gaps.";
            return ResponseEntity.ok(fallbackToLocalEditor(request, note, response));

        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ErrorResponse.builder()
                    .error("AI editor unavailable")
                    .message(e.getMessage())
                    .status(HttpStatus.SERVICE_UNAVAILABLE.value())
                    .build());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                .body(ErrorResponse.builder()
                    .error("AI request too large")
                    .message(e.getMessage())
                    .status(HttpStatus.BAD_REQUEST.value())
                    .build());
        } catch (Exception e) {
            return failure(HttpStatus.INTERNAL_SERVER_ERROR, "AI resume editing failed", e);
        }
    }

    /**
     * Records what the person did with the suggestions they were shown.
     *
     * <p>Feedback is optional and consent-gated. It is written to its own
     * de-identified stream, never to the keyword observations that feed the
     * score-lift gate. A missing consent flag is not an error: the response says
     * the feedback was not recorded, and the evaluation remains unaffected.
     */
    @PostMapping("/edit-resume/feedback")
    public ResponseEntity<?> recordSuggestionFeedback(
            @Valid @RequestBody SuggestionFeedbackRequest request,
            Authentication authentication) {
        String subjectHash = subjectHash(authentication);
        if (subjectHash == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ErrorResponse.builder()
                    .error("Unauthorized")
                    .message("Sign in before recording suggestion feedback.")
                    .status(HttpStatus.UNAUTHORIZED.value())
                    .build());
        }

        if (request.getRecommendations() == null) {
            return ResponseEntity.badRequest()
                .body(ErrorResponse.builder()
                    .error("Suggestion feedback required")
                    .message("At least one VERIFIED or SUGGESTED term is required.")
                    .status(HttpStatus.BAD_REQUEST.value())
                    .build());
        }
        for (SuggestionFeedbackRequest.Item item : request.getRecommendations()) {
            if (item == null
                || (item.getTier() != EditorTier.VERIFIED && item.getTier() != EditorTier.SUGGESTED)) {
                return ResponseEntity.badRequest()
                    .body(ErrorResponse.builder()
                        .error("Unreviewable suggestion")
                        .message("Only VERIFIED and SUGGESTED terms can receive feedback.")
                        .status(HttpStatus.BAD_REQUEST.value())
                        .build());
            }
        }

        int written = resumeCorpusStore.recordSuggestionFeedback(subjectHash, request);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("recorded", written > 0);
        response.put("feedbackRows", written);
        if (written == 0) {
            if (!resumeCorpusStore.isEnabled()) {
                response.put("reason", "corpus_disabled");
            } else if (!request.isConsentToTraining()) {
                response.put("reason", "consent_required");
            } else {
                response.put("reason", "not_recorded");
            }
        }
        return ResponseEntity.ok(response);
    }

    /** One requested term and whether the report found adjacent evidence for it. */
    private record Candidate(String term, boolean implicitSupport) {
    }

    private static void addCandidates(Map<String, Candidate> target,
                                      List<String> terms,
                                      boolean implicitSupport) {
        if (terms == null) {
            return;
        }
        for (String term : terms) {
            if (term == null || term.isBlank()) {
                continue;
            }
            String trimmed = term.trim();
            String key = trimmed.toLowerCase(Locale.ROOT);
            Candidate existing = target.get(key);
            // A term reported as PARTIAL is allowed to override the same term
            // arriving in the missing list. Adjacent evidence is the more
            // informative classification and must not be lost to ordering.
            if (existing == null || (!existing.implicitSupport() && implicitSupport)) {
                target.put(key, new Candidate(trimmed, implicitSupport));
            }
        }
    }

    private static String labelFor(EditorTier tier, Double observedLift) {
        return switch (tier) {
            case MATCHED -> "Verified Skill";
            case VERIFIED -> "High-Impact Addition"
                + (observedLift == null ? "" : " (+" + number(observedLift) + " pts historical)");
            case SUGGESTED -> "Experimental Suggestion (Unvalidated — Candidate review required)";
            case OMITTED -> "Hidden";
        };
    }

    private static String number(double value) {
        if (value == Math.rint(value)) {
            return String.format(Locale.ROOT, "%.0f", value);
        }
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private static String omittedNote(Map<String, Candidate> candidates,
                                      List<EditorRecommendation> recommendations) {
        if (candidates.isEmpty()) {
            return "The AI editor did not run: no missing or related skills were supplied. "
                + "The automatic editor below only surfaces wording your resume already supports.";
        }
        boolean anyAdjacent = recommendations.stream().anyMatch(EditorRecommendation::isImplicitSupport);
        if (!anyAdjacent) {
            return "The AI editor did not run: none of the requested terms has adjacent evidence "
                + "in the resume, so suggesting them would invent experience. The automatic editor "
                + "below only surfaces wording your resume already supports.";
        }
        return "The AI editor did not run: no requested term is in the suggested or verified tier. "
            + "The automatic editor below only surfaces wording your resume already supports.";
    }

    private static String successNote(Set<String> verified, Set<String> suggested) {
        List<String> parts = new ArrayList<>();
        if (!verified.isEmpty()) {
            parts.add("The AI editor ran with verified keywords: " + String.join(", ", verified) + ".");
        }
        if (!suggested.isEmpty()) {
            parts.add("It also considered experimental suggestions for: " + String.join(", ", suggested)
                + ". Those do not change the match score; review every bracketed line.");
        }
        return String.join(" ", parts);
    }

    private static final Pattern BRACKETED_ADDITION = Pattern.compile("\\[[^\\[\\]]*\\]");

    /**
     * Best-effort mapping from a tier to the model's actual bracketed phrase.
     * A model may decline to add a term even when the gate allows it; leaving
     * the field empty is more honest than inventing a phrase for it.
     */
    private static void attachBracketedAdditions(List<EditorRecommendation> recommendations,
                                                 String draft) {
        if (draft == null || draft.isEmpty()) {
            return;
        }
        List<String> spans = new ArrayList<>();
        Matcher matcher = BRACKETED_ADDITION.matcher(draft);
        while (matcher.find()) {
            spans.add(matcher.group());
        }
        for (EditorRecommendation recommendation : recommendations) {
            if (recommendation.getTier() != EditorTier.VERIFIED
                    && recommendation.getTier() != EditorTier.SUGGESTED) {
                continue;
            }
            String keyword = recommendation.getKeyword().toLowerCase(Locale.ROOT);
            for (String span : spans) {
                if (span.toLowerCase(Locale.ROOT).contains(keyword)) {
                    recommendation.setBracketedAddition(span);
                    break;
                }
            }
        }
    }

    /**
     * What the user gets when the model breaks the rule or no term reaches the
     * suggested/verified tier. The local editor rewrites only what the resume
     * already evidences and reports the rest as gaps, so it is always a truthful
     * answer — just not a model-written one. Saying so is part of the answer: a
     * panel headed "AI-edited resume" holding the local editor's work would be
     * a lie about its own provenance.
     */
    private Map<String, Object> fallbackToLocalEditor(ResumeEditRequest request,
                                                      String note,
                                                      Map<String, Object> response) {
        JobPosting job = request.getJob();
        if (job == null) {
            job = JobPosting.builder().description(request.getJobDescription()).build();
        }

        ResumeEditResult local = resumeEditorService.autoEdit(
            request.getOriginalResume(), request.getResumeName(), job);

        response.put("editedResume", local.getEditedResume());
        response.put("fallback", true);
        response.put("note", note);
        return response;
    }

    @PostMapping("/edit-resume/auto")
    public ResponseEntity<?> autoEditResume(@Valid @RequestBody EvaluationRequest request) {
        try {
            ResumeEditResult result = resumeEditorService.autoEdit(
                request.getResumeText(),
                request.getResumeName(),
                request.getJob()
            );
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            return failure(HttpStatus.INTERNAL_SERVER_ERROR, "Automatic resume editing failed", e);
        }
    }

    /**
     * A cover letter drafted from the evaluation. Local and deterministic: the
     * claim in every paragraph is a line the resume already contains.
     */
    @PostMapping("/cover-letter")
    public ResponseEntity<?> draftCoverLetter(@Valid @RequestBody CoverLetterRequest request) {
        try {
            CoverLetterResponse letter = coverLetterService.draft(request);
            return ResponseEntity.ok(letter);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                .body(ErrorResponse.builder()
                    .error("Cover letter not drafted")
                    .message(e.getMessage())
                    .status(HttpStatus.BAD_REQUEST.value())
                    .build());
        } catch (Exception e) {
            return failure(HttpStatus.INTERNAL_SERVER_ERROR, "Cover letter drafting failed", e);
        }
    }

    /**
     * The posting's requirement lines, turned into the questions to be ready for.
     * Also local and deterministic — the same input always gives the same sheet.
     */
    @PostMapping("/interview-prep")
    public ResponseEntity<?> prepareInterview(@Valid @RequestBody InterviewPrepRequest request) {
        try {
            InterviewPrepResponse prep = interviewPrepService.prep(request);
            return ResponseEntity.ok(prep);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                .body(ErrorResponse.builder()
                    .error("Interview questions not prepared")
                    .message(e.getMessage())
                    .status(HttpStatus.BAD_REQUEST.value())
                    .build());
        } catch (Exception e) {
            return failure(HttpStatus.INTERNAL_SERVER_ERROR, "Interview preparation failed", e);
        }
    }

    @PostMapping("/generate-pdf")
    public ResponseEntity<?> generatePDF(@Valid @RequestBody DocumentRequest request) {
        try {
            String resumeText = request.getResumeText();
            String resumeName = request.getResumeName();
            if (resumeName == null || resumeName.isBlank()) {
                resumeName = "edited-resume.pdf";
            }

            byte[] pdfBytes = pdfGenerator.generateResumePDF(resumeText, resumeName);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_PDF);
            headers.setContentDisposition(DownloadNames.attachment(
                DownloadNames.safe(resumeName, "edited-resume", ".pdf")));

            return ResponseEntity.ok()
                .headers(headers)
                .body(pdfBytes);

        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                .body(ErrorResponse.builder()
                    .error("PDF generation failed")
                    .message(e.getMessage())
                    .status(HttpStatus.BAD_REQUEST.value())
                    .build());
        } catch (IOException e) {
            return failure(HttpStatus.INTERNAL_SERVER_ERROR, "PDF generation failed", e);
        } catch (Exception e) {
            return failure(HttpStatus.INTERNAL_SERVER_ERROR, "PDF generation failed", e);
        }
    }

    @PostMapping("/generate-docx")
    public ResponseEntity<?> generateDOCX(@Valid @RequestBody DocumentRequest request) {
        try {
            String resumeText = request.getResumeText();
            String resumeName = request.getResumeName();
            if (resumeName == null || resumeName.isBlank()) {
                resumeName = "edited-resume.docx";
            }

            byte[] docxBytes = docxGenerator.generateResumeDocx(resumeText);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.parseMediaType(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"));
            headers.setContentDisposition(DownloadNames.attachment(
                DownloadNames.safe(resumeName, "edited-resume", ".docx")));

            return ResponseEntity.ok()
                .headers(headers)
                .body(docxBytes);

        } catch (Exception e) {
            return failure(HttpStatus.INTERNAL_SERVER_ERROR, "DOCX generation failed", e);
        }
    }

    @PostMapping("/improve-suggestions")
    public ResponseEntity<?> getImprovementSuggestions(
            @Valid @RequestBody ImprovementSuggestionsRequest request) {
        try {
            String suggestions = aiResumeEditor.suggestResumeImprovements(
                request.getResume(), request.getJobDescription());

            Map<String, String> response = new HashMap<>();
            response.put("suggestions", suggestions);

            return ResponseEntity.ok(response);

        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ErrorResponse.builder()
                    .error("AI editor unavailable")
                    .message(e.getMessage())
                    .status(HttpStatus.SERVICE_UNAVAILABLE.value())
                    .build());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                .body(ErrorResponse.builder()
                    .error("AI request too large")
                    .message(e.getMessage())
                    .status(HttpStatus.BAD_REQUEST.value())
                    .build());
        } catch (Exception e) {
            return failure(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to generate suggestions", e);
        }
    }

    private String subjectHash(Authentication authentication) {
        // Consent storage is account-linked so deletion can be exact. An
        // unauthenticated caller can still evaluate; it just cannot opt in.
        if (authentication == null
                || authentication instanceof org.springframework.security.authentication.AnonymousAuthenticationToken) {
            return null;
        }
        return ResumeCorpusStore.subjectHash(authentication.getName());
    }

    /**
     * A 500 whose body says nothing about what broke.
     *
     * <p>These handlers used to put {@code e.getMessage()} in the response. For
     * a null pointer that is a paragraph of internal class names; for an I/O
     * failure it is a filesystem path. Neither is the caller's business, and both
     * are useful to someone probing the server. The detail goes to the log, keyed
     * by the same generic sentence the caller sees.
     */
    private ResponseEntity<ErrorResponse> failure(HttpStatus status, String what, Exception e) {
        logger.error("{}: {}", what, e.toString(), e);
        return ResponseEntity.status(status)
            .body(ErrorResponse.builder()
                .error(what)
                .message("Something went wrong while handling this request. It has been logged.")
                .status(status.value())
                .build());
    }

    private static class HealthResponse {
        private final String status;
        private final String timestamp;

        public HealthResponse(String status, String timestamp) {
            this.status = status;
            this.timestamp = timestamp;
        }

        public String getStatus() { return status; }
        public String getTimestamp() { return timestamp; }
    }
}
