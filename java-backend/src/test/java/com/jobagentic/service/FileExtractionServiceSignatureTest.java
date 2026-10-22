package com.jobagentic.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The extension is a claim; the first bytes are evidence. A file called
 * resume.pdf used to be handed straight to PDFBox whatever it actually was.
 */
class FileExtractionServiceSignatureTest {

    @Test
    void acceptsARealPdfHeader() {
        assertTrue(FileExtractionService.looksLike("pdf", "%PDF-1.7\n...".getBytes()));
    }

    @Test
    void acceptsAZipContainerForDocx() {
        assertTrue(FileExtractionService.looksLike("docx", new byte[] {0x50, 0x4B, 0x03, 0x04, 0x14, 0x00}));
    }

    @Test
    void acceptsBothWordContainersForDoc() {
        assertTrue(FileExtractionService.looksLike("doc", new byte[] {0x50, 0x4B, 0x03, 0x04, 0x14, 0x00}));
        assertTrue(FileExtractionService.looksLike("doc",
            new byte[] {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, 0x00}));
    }

    @Test
    void refusesAFileWhoseBytesDisagreeWithItsName() {
        assertFalse(FileExtractionService.looksLike("pdf", "just some text".getBytes()));
        assertFalse(FileExtractionService.looksLike("docx", "%PDF-1.7".getBytes()));
        assertFalse(FileExtractionService.looksLike("pdf", new byte[] {0x50, 0x4B, 0x03, 0x04}));
        assertFalse(FileExtractionService.looksLike("doc", new byte[] {'G', 'I', 'F', '8'}));
    }

    @Test
    void refusesSomethingTooShortToTell() {
        assertFalse(FileExtractionService.looksLike("pdf", new byte[] {0x25, 0x50}));
        assertFalse(FileExtractionService.looksLike("pdf", new byte[0]));
        assertFalse(FileExtractionService.looksLike("pdf", null));
    }

    @Test
    void refusesAnUnknownExtension() {
        assertFalse(FileExtractionService.looksLike("exe", new byte[] {0x4D, 0x5A, 0x00, 0x00}));
        assertFalse(FileExtractionService.looksLike("", new byte[] {0x50, 0x4B, 0x03, 0x04}));
    }
}
