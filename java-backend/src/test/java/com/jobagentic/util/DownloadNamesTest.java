package com.jobagentic.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The download name comes from a request body. These are the names that used to
 * produce a broken or dangerous Content-Disposition header.
 */
class DownloadNamesTest {

    @Test
    void keepsAnOrdinaryName() {
        assertEquals("edited-resume.pdf", DownloadNames.safe("edited-resume.pdf", "edited-resume", ".pdf"));
        assertEquals("Alex-Doe-Resume.docx",
            DownloadNames.safe("Alex-Doe-Resume.docx", "edited-resume", ".docx"));
    }

    @Test
    void stripsAnyDirectoryPart() {
        assertEquals("resume.pdf",
            DownloadNames.safe("../../etc/resume.pdf", "edited-resume", ".pdf"));
        assertEquals("resume.pdf",
            DownloadNames.safe("C:\\Users\\me\\resume.pdf", "edited-resume", ".pdf"));
    }

    @Test
    void removesQuoteAndControlCharacters() {
        assertEquals("evilname.txt",
            DownloadNames.safe("evil\"name.txt", "edited-resume", ".txt"));

        String withCrlf = DownloadNames.safe("a.txt\r\nSet-Cookie: pwned=1", "edited-resume", ".txt");
        assertFalse(withCrlf.contains("\r"));
        assertFalse(withCrlf.contains("\n"));
        assertFalse(withCrlf.contains(" "));
        assertFalse(withCrlf.contains(":"));
    }

    @Test
    void alwaysEndsInTheExpectedExtension() {
        assertEquals("something.pdf", DownloadNames.safe("something", "edited-resume", ".pdf"));
        assertEquals("something.pdf", DownloadNames.safe("something.exe", "edited-resume", ".pdf"));
        assertEquals("multi.part.docx", DownloadNames.safe("multi.part.docx", "edited-resume", ".docx"));
    }

    @Test
    void neverReturnsNothing() {
        assertEquals("edited-resume.pdf", DownloadNames.safe(null, "edited-resume", ".pdf"));
        assertEquals("edited-resume.pdf", DownloadNames.safe("   ", "edited-resume", ".pdf"));
        assertEquals("edited-resume.pdf", DownloadNames.safe("..", "edited-resume", ".pdf"));
        assertEquals("edited-resume.pdf", DownloadNames.safe("\"\"\"", "edited-resume", ".pdf"));
    }

    @Test
    void buildsARealAttachmentHeader() {
        String header = DownloadNames.attachment("Alex Doe Résumé.pdf").toString();

        assertTrue(header.startsWith("attachment"), "expected an attachment disposition, got: " + header);
        assertTrue(header.contains("filename"), header);
        // RFC 5987 form for a non-ASCII name, which is what browsers actually use.
        assertTrue(header.contains("filename*="), header);
    }
}
