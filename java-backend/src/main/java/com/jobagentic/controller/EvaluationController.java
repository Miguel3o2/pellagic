package com.jobagentic.controller;

import com.jobagentic.dto.CoverLetterRequest;
import com.jobagentic.dto.CoverLetterResponse;
import com.jobagentic.dto.EvaluationRequest;
import com.jobagentic.dto.ErrorResponse;
import com.jobagentic.dto.InterviewPrepRequest;
import com.jobagentic.dto.InterviewPrepResponse;
import com.jobagentic.dto.ResumeEditRequest;
import com.jobagentic.dto.ResumeEditResult;
import com.jobagentic.model.EvaluationReport;
import com.jobagentic.model.JobPosting;
import com.jobagentic.service.AIResumeEditor;
import com.jobagentic.service.CoverLetterService;
import com.jobagentic.service.DOCXGenerator;
import com.jobagentic.service.EvaluationService;
import com.jobagentic.service.FileExtractionService;
import com.jobagentic.service.InterviewPrepService;
import com.jobagentic.service.PDFGenerator;
import com.jobagentic.service.ResumeEditGuard;
import com.jobagentic.service.ResumeEditorService;
import com.jobagentic.util.DownloadNames;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

    @Autowired
    public EvaluationController(EvaluationService evaluationService,
                                FileExtractionService fileExtractionService,
                                AIResumeEditor aiResumeEditor,
                                ResumeEditorService resumeEditorService,
                                PDFGenerator pdfGenerator,
                                DOCXGenerator docxGenerator,
                                CoverLetterService coverLetterService,
                                InterviewPrepService interviewPrepService) {
        this.evaluationService = evaluationService;
        this.fileExtractionService = fileExtractionService;
        this.aiResumeEditor = aiResumeEditor;
        this.resumeEditorService = resumeEditorService;
        this.pdfGenerator = pdfGenerator;
        this.docxGenerator = docxGenerator;
        this.coverLetterService = coverLetterService;
        this.interviewPrepService = interviewPrepService;
    }

    @GetMapping("/health")
    public ResponseEntity<?> healthCheck() {
        return ResponseEntity.ok()
            .body(new HealthResponse("ok", java.time.Instant.now().toString()));
    }

    @PostMapping("/evaluate")
    public ResponseEntity<?> evaluateResume(@Valid @RequestBody EvaluationRequest request) {
        try {
            EvaluationReport report = evaluationService.evaluateResume(request);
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
            @RequestParam("job") String jobJson) {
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

            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            com.jobagentic.model.JobPosting job = mapper.readValue(jobJson, com.jobagentic.model.JobPosting.class);

            EvaluationRequest request = EvaluationRequest.builder()
                .resumeText(resumeText)
                .resumeName(resumeName)
                .job(job)
                .build();

            EvaluationReport report = evaluationService.evaluateResume(request);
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
            String raw = aiResumeEditor.editResumeWithMissingSkills(
                request.getOriginalResume(),
                request.getMissingSkills(),
                request.getJobDescription()
            );

            // The model is asked to add and only to add, marking every addition.
            // Models do not always comply, and an unmarked rewrite is a resume
            // its owner cannot defend in a screen, so the draft is checked here
            // and thrown away rather than shown.
            String draft = ResumeEditGuard.sanitize(raw);
            List<String> violations = ResumeEditGuard.violations(request.getOriginalResume(), draft);

            Map<String, Object> response = new HashMap<>();
            response.put("originalResume", request.getOriginalResume());

            if (violations.isEmpty()) {
                response.put("editedResume", draft);
                return ResponseEntity.ok(response);
            }

            logger.warn("Discarded an AI resume draft for {}: {}",
                request.getResumeName(), String.join("; ", violations));
            return ResponseEntity.ok(fallbackToLocalEditor(request, violations, response));

        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ErrorResponse.builder()
                    .error("AI editor unavailable")
                    .message(e.getMessage())
                    .status(HttpStatus.SERVICE_UNAVAILABLE.value())
                    .build());
        } catch (Exception e) {
            return failure(HttpStatus.INTERNAL_SERVER_ERROR, "AI resume editing failed", e);
        }
    }

    /**
     * What the user gets when the model breaks the rule. The local editor
     * rewrites only what the resume already evidences and reports the rest as
     * gaps, so it is always a truthful answer — just not a model-written one.
     * Saying so is part of the answer: a panel headed "AI-edited resume" holding
     * the local editor's work would be a lie about its own provenance.
     */
    private Map<String, Object> fallbackToLocalEditor(ResumeEditRequest request,
                                                      List<String> violations,
                                                      Map<String, Object> response) {
        JobPosting job = request.getJob();
        if (job == null) {
            job = JobPosting.builder().description(request.getJobDescription()).build();
        }

        ResumeEditResult local = resumeEditorService.autoEdit(
            request.getOriginalResume(), request.getResumeName(), job);

        response.put("editedResume", local.getEditedResume());
        response.put("fallback", true);
        response.put("note",
            "The model rewrote parts of the resume without marking them, so its draft was discarded: "
                + String.join("; ", violations)
                + ". What follows is the automatic editor's work, which keeps what your resume already "
                + "evidences and reports the rest as gaps.");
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
    public ResponseEntity<?> generatePDF(@RequestBody Map<String, String> request) {
        try {
            String resumeText = request.get("resumeText");
            String resumeName = request.getOrDefault("resumeName", "edited-resume.pdf");

            if (resumeText == null || resumeText.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(ErrorResponse.builder()
                        .error("Resume text is required")
                        .message("No resume text provided")
                        .status(HttpStatus.BAD_REQUEST.value())
                        .build());
            }

            byte[] pdfBytes = pdfGenerator.generateResumePDF(resumeText, resumeName);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_PDF);
            headers.setContentDisposition(DownloadNames.attachment(
                DownloadNames.safe(resumeName, "edited-resume", ".pdf")));

            return ResponseEntity.ok()
                .headers(headers)
                .body(pdfBytes);

        } catch (IOException e) {
            return failure(HttpStatus.INTERNAL_SERVER_ERROR, "PDF generation failed", e);
        } catch (Exception e) {
            return failure(HttpStatus.INTERNAL_SERVER_ERROR, "PDF generation failed", e);
        }
    }

    @PostMapping("/generate-docx")
    public ResponseEntity<?> generateDOCX(@RequestBody Map<String, String> request) {
        try {
            String resumeText = request.get("resumeText");
            String resumeName = request.getOrDefault("resumeName", "edited-resume.docx");

            if (resumeText == null || resumeText.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(ErrorResponse.builder()
                        .error("Resume text is required")
                        .message("No resume text provided")
                        .status(HttpStatus.BAD_REQUEST.value())
                        .build());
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
    public ResponseEntity<?> getImprovementSuggestions(@RequestBody Map<String, String> request) {
        try {
            String resume = request.get("resume");
            String jobDescription = request.get("jobDescription");

            if (resume == null || jobDescription == null) {
                return ResponseEntity.badRequest()
                    .body(ErrorResponse.builder()
                        .error("Resume and job description are required")
                        .message("Missing required fields")
                        .status(HttpStatus.BAD_REQUEST.value())
                        .build());
            }

            String suggestions = aiResumeEditor.suggestResumeImprovements(resume, jobDescription);

            Map<String, String> response = new HashMap<>();
            response.put("suggestions", suggestions);

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            return failure(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to generate suggestions", e);
        }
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
