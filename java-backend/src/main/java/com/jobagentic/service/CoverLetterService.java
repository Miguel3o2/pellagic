package com.jobagentic.service;

import com.jobagentic.dto.CoverLetterRequest;
import com.jobagentic.dto.CoverLetterResponse;
import com.jobagentic.model.EvaluationReport;
import com.jobagentic.model.EvidenceRow;
import com.jobagentic.model.JobPosting;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Drafts a cover letter from the evaluation, without a model.
 *
 * <p>The claim in every paragraph is a line the resume already contains, quoted
 * word for word, sitting under the requirement it answers. Nothing is turned
 * into a claim the resume does not make. That is the point of doing it this way:
 * a letter that overstates is worse than no letter, and paraphrasing is where
 * overstating starts.
 *
 * <p>What it deliberately does not do is interpret the omissions. Requirements
 * that nothing in the resume answers are handed back to the caller so the screen
 * can show them, but they stay out of the letter, because a letter is the
 * applicant's argument and not the auditor's report.
 */
@Service
public class CoverLetterService {

    /** Three proofs make a letter; six make an appendix. */
    private static final int MAX_CLAIMS = 3;

    /** A posting line longer than this is cut at a word boundary, so it stays one line. */
    private static final int MAX_REQUIREMENT_CHARS = 150;

    /** Used when the caller could not work out a name. Visible on purpose. */
    private static final String NAME_PLACEHOLDER = "[your name]";

    private static final DateTimeFormatter LETTER_DATE =
        DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

    public CoverLetterResponse draft(CoverLetterRequest request) {
        EvaluationReport report = request == null ? null : request.getReport();
        if (report == null) {
            throw new IllegalArgumentException("A report is required to draft a cover letter.");
        }
        JobPosting job = report.getJob();
        if (job == null || blank(job.getTitle())) {
            throw new IllegalArgumentException("That report has no role to write about.");
        }

        List<EvidenceRow> evidence = report.getEvidence() == null ? List.of() : report.getEvidence();
        List<EvidenceRow> claims = evidence.stream()
            .filter(row -> !blank(row.getQuote()))
            .filter(row -> !blank(row.getRequirement()))
            .limit(MAX_CLAIMS)
            .toList();
        List<String> omitted = evidence.stream()
            .filter(row -> blank(row.getQuote()))
            .map(EvidenceRow::getRequirement)
            .filter(requirement -> !blank(requirement))
            .toList();

        List<String> notes = new ArrayList<>();
        notes.add(
            "Every claim above is a line your resume already contains, quoted word for word. "
                + "Rewrite the wording in your own voice before you send it, and do not add anything "
                + "the quotes do not cover.");
        notes.add(
            "The draft was assembled locally from your report. No model was involved and nothing was invented.");

        if (claims.isEmpty()) {
            notes.add(
                "Nothing in the posting could be matched to a line in the resume, so the letter carries no "
                    + "evidence yet. Score a fuller resume against this posting before you send it.");
        } else if (omitted.size() > 0) {
            notes.add(
                "The posting also asks for things nothing in your resume answers. They are listed beside the "
                    + "letter: decide before you send it whether you can speak to them.");
        }

        return CoverLetterResponse.builder()
            .letter(compose(request.getCandidateName(), job, claims))
            .grounding(claims)
            .omitted(omitted)
            .notes(notes)
            .build();
    }

    private String compose(String candidateName, JobPosting job, List<EvidenceRow> claims) {
        StringBuilder letter = new StringBuilder();

        letter.append(LocalDate.now().format(LETTER_DATE)).append("\n\n");
        letter.append("Dear ").append(addressee(job.getCompany())).append(",\n\n");
        letter.append("I am applying for the ").append(job.getTitle().trim()).append(" role.\n\n");

        if (claims.isEmpty()) {
            letter.append(
                "I have read the posting closely. I am not going to describe myself in adjectives, and I would "
                    + "rather answer your questions directly than pad this page, but I would welcome the chance "
                    + "to talk about the role.\n\n");
        } else {
            letter.append(
                "I am not going to describe myself in adjectives. Below is the substance: each requirement "
                    + "your posting states, beside the line from my resume that answers it. I would rather talk "
                    + "through the detail than pad this page.\n\n");

            for (EvidenceRow claim : claims) {
                letter.append(shorten(claim.getRequirement())).append("\n");
                letter.append("    \"").append(claim.getQuote().trim()).append("\"\n\n");
            }

            letter.append(
                "I would welcome the chance to go through any of this in more detail. Thank you for your "
                    + "time.\n\n");
        }

        letter.append("Sincerely,\n");
        letter.append(blank(candidateName) ? NAME_PLACEHOLDER : candidateName.trim()).append("\n");

        return letter.toString();
    }

    private static String addressee(String company) {
        return blank(company) ? "hiring team" : company.trim() + " hiring team";
    }

    /** Keeps a posting line to a length that sits in a letter as one line. */
    private static String shorten(String requirement) {
        String cleaned = requirement == null ? "" : requirement.replaceAll("\\s+", " ").trim();
        if (cleaned.length() <= MAX_REQUIREMENT_CHARS) {
            return cleaned;
        }
        int cut = cleaned.lastIndexOf(' ', MAX_REQUIREMENT_CHARS);
        return cleaned.substring(0, cut > 0 ? cut : MAX_REQUIREMENT_CHARS) + "...";
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
