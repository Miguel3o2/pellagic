package com.jobagentic.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Service
public class PDFGenerator {

    public byte[] generateResumePDF(String resumeText, String resumeName) throws IOException {
        try (PDDocument document = new PDDocument()) {
            PDFont font = PDType1Font.HELVETICA;
            float fontSize = 12;
            float margin = 50;
            float width = PDRectangle.A4.getWidth() - 2 * margin;
            float lineHeight = fontSize * 1.5f;

            List<String> allLines = new ArrayList<>();
            String[] originalLines = resumeText.split("\n");

            for (String line : originalLines) {
                String[] words = line.split(" ");
                StringBuilder currentLine = new StringBuilder();

                for (String word : words) {
                    String testLine = currentLine.length() > 0 ?
                        currentLine + " " + word : word;

                    float textWidth = font.getStringWidth(testLine) / 1000 * fontSize;

                    if (textWidth > width && currentLine.length() > 0) {
                        allLines.add(currentLine.toString());
                        currentLine = new StringBuilder(word);
                    } else {
                        currentLine.append(currentLine.length() > 0 ? " " : "").append(word);
                    }
                }

                if (currentLine.length() > 0) {
                    allLines.add(currentLine.toString());
                }
            }

            float pageHeight = PDRectangle.A4.getHeight() - 2 * margin;
            int linesPerPage = (int) (pageHeight / lineHeight);
            int totalPages = (int) Math.ceil((double) allLines.size() / linesPerPage);

            for (int pageNum = 0; pageNum < totalPages; pageNum++) {
                PDPage page = new PDPage(PDRectangle.A4);
                document.addPage(page);

                try (PDPageContentStream contentStream = new PDPageContentStream(document, page)) {
                    contentStream.setFont(font, fontSize);
                    contentStream.beginText();
                    contentStream.newLineAtOffset(margin, PDRectangle.A4.getHeight() - margin);

                    int startLine = pageNum * linesPerPage;
                    int endLine = Math.min(startLine + linesPerPage, allLines.size());

                    for (int i = startLine; i < endLine; i++) {
                        contentStream.showText(allLines.get(i));
                        contentStream.newLineAtOffset(0, -lineHeight);
                    }

                    contentStream.endText();
                }
            }

            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            document.save(outputStream);
            return outputStream.toByteArray();
        } catch (IllegalArgumentException e) {
            // Helvetica is one of PDF's standard fonts and only covers Latin-1.
            // An emoji or a CJK name makes PDFBox reject the text deep in the
            // writer, which used to surface as a generic 500. The caller can act
            // on this message; the original cause stays in the log.
            throw new IllegalArgumentException(
                "The PDF font cannot encode some characters in this resume. "
                    + "Remove emoji or non-Latin characters, or download the DOCX instead.",
                e);
        }
    }
}
