package com.jobagentic.service;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

/** Renders plain resume text into a single-column .docx: name larger, section headings bold, rest body text. */
@Service
public class DOCXGenerator {

    private static final List<String> SECTION_WORDS = List.of(
        "summary", "profile", "objective", "experience", "work experience",
        "professional experience", "employment", "education", "skills",
        "technical skills", "core skills", "key skills", "projects", "project",
        "certifications", "certification", "awards", "award", "publications",
        "publication", "contact", "interests", "activities", "languages"
    );

    public byte[] generateResumeDocx(String resumeText) throws IOException {
        try (XWPFDocument document = new XWPFDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            boolean nameWritten = false;
            for (String raw : resumeText.replace("\r\n", "\n").replace("\r", "\n").split("\n", -1)) {
                String line = raw.trim();
                XWPFParagraph paragraph = document.createParagraph();
                XWPFRun run = paragraph.createRun();

                if (!nameWritten && !line.isEmpty()) {
                    run.setBold(true);
                    run.setFontSize(18);
                    nameWritten = true;
                } else if (isHeading(line)) {
                    run.setBold(true);
                    run.setFontSize(13);
                    paragraph.setSpacingBefore(160);
                } else {
                    run.setFontSize(11);
                }

                run.setText(raw);
            }

            document.write(out);
            return out.toByteArray();
        }
    }

    private boolean isHeading(String line) {
        if (line.isEmpty() || line.length() > 42) {
            return false;
        }
        String lower = line.toLowerCase();
        return SECTION_WORDS.stream().anyMatch(word -> lower.equals(word)
            || lower.startsWith(word + ":")
            || lower.startsWith(word + " &")
            || lower.startsWith(word + " and"))
            || (line.equals(line.toUpperCase()) && line.matches("[A-Z &/]+"));
    }
}
