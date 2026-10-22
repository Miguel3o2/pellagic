package com.jobagentic.service;

import com.jobagentic.dto.InterviewPrepRequest;
import com.jobagentic.dto.InterviewPrepResponse;
import com.jobagentic.dto.InterviewQuestion;
import com.jobagentic.model.EvaluationReport;
import com.jobagentic.model.EvidenceRow;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns the posting's own requirement lines into the questions to be ready for.
 *
 * <p>The report has already decided whether the resume answers each requirement,
 * so the same judgement is carried over: a question with a supporting line is
 * <em>covered</em>, and one without is <em>open</em>. The open ones are the useful
 * half, because they are where an interview goes wrong.
 */
@Service
public class InterviewPrepService {

    /** The report carries at most six requirement lines; ask about all of them. */
    private static final int MAX_QUESTIONS = 6;

    /**
     * The prompts, rotated in order so that a sheet of six does not read as one
     * question asked six times.
     *
     * <p>They are deliberately non-committal about their subject — "this", "it" —
     * because the subject is the posting's own line, shown directly above the
     * question. Posting lines are written as demands ("Own retrieval and ranking",
     * "Mentor four engineers"), and splicing one into a sentence produces "the
     * work you have done on mentor four engineers". Leaving the subject as a label
     * avoids inventing grammar the posting never had.
     */
    private static final List<String> QUESTIONS = List.of(
        "Walk me through the work you have done on this, and what you owned.",
        "What has been the hardest part of this, and how did you handle it?",
        "What results can you point to on this?",
        "How would you take this on in your first ninety days?",
        "Where have you been wrong about this, and what changed afterwards?");

    public InterviewPrepResponse prep(InterviewPrepRequest request) {
        EvaluationReport report = request == null ? null : request.getReport();
        if (report == null) {
            throw new IllegalArgumentException("A report is required to prepare interview questions.");
        }

        List<EvidenceRow> evidence = report.getEvidence() == null ? List.of() : report.getEvidence();
        List<InterviewQuestion> questions = new ArrayList<>();

        for (EvidenceRow row : evidence) {
            if (questions.size() >= MAX_QUESTIONS) break;
            if (blank(row.getRequirement())) continue;

            boolean covered = !blank(row.getQuote());
            questions.add(InterviewQuestion.builder()
                .question(QUESTIONS.get(questions.size() % QUESTIONS.size()))
                .requirement(row.getRequirement().trim())
                .evidence(covered ? row.getQuote().trim() : null)
                .readiness(covered ? "covered" : "open")
                .note(covered
                    ? "Your resume already carries a line for this. Have the numbers and the context behind "
                        + "it ready to expand on."
                    : "Nothing in your resume answers this. Decide before the interview whether you can speak "
                        + "to it. If you cannot, treat it as a real gap rather than improvising.")
                .build());
        }

        List<String> notes = new ArrayList<>();
        if (questions.isEmpty()) {
            notes.add(
                "This posting has no requirement lines that could be turned into questions. A fuller posting "
                    + "gives better questions.");
        } else {
            notes.add(
                "Each question is asked about a line from the posting, shown above it. The posting never asks "
                    + "about anything else, and the prompts are not an interviewer's script.");
            notes.add(
                "\"Covered\" means a line in your resume already answers it. \"Open\" means nothing does — the "
                    + "same judgement the report makes, read as a question.");
        }
        notes.add("Nothing here is stored. It is derived from the report you have open.");

        return InterviewPrepResponse.builder().questions(questions).notes(notes).build();
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
