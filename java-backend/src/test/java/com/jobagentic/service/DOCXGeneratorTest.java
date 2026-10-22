package com.jobagentic.service;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DOCXGeneratorTest {

    private final DOCXGenerator generator = new DOCXGenerator();
    private final DocxTextExtractor extractor = new DocxTextExtractor();

    @Test
    void roundTripsResumeTextIntoAReadableDocx() throws IOException {
        String resume = "Alex Doe\n"
            + "alex@example.com  ·  Remote\n\n"
            + "EXPERIENCE\n"
            + "Senior Engineer, Acme — 2019–Present\n"
            + "• Built ranking services in Python.\n\n"
            + "SKILLS\n"
            + "Python, Kubernetes\n";

        byte[] docx = generator.generateResumeDocx(resume);

        assertTrue(docx.length > 0);
        // A .docx is a zip archive: it must start with the "PK" magic bytes.
        assertEquals('P', (char) docx[0]);
        assertEquals('K', (char) docx[1]);

        String text = extractor.extractText(docx, "alex.docx");
        assertTrue(text.contains("Alex Doe"), text);
        assertTrue(text.contains("Senior Engineer, Acme"), text);
        assertTrue(text.contains("Kubernetes"), text);
    }
}
