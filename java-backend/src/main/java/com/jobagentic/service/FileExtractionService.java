package com.jobagentic.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Picks an extractor for an uploaded file — after checking the bytes, not just
 * the name.
 *
 * <p>The extension used to be the only check. That is a claim by the uploader,
 * not evidence: a file called {@code resume.pdf} could be anything at all, and
 * the bytes were then handed to PDFBox or POI. Both parse a container format,
 * so hostile input is exactly the input they are worst at.
 *
 * <p>Three checks now:
 *
 * <ol>
 *   <li><b>The name has a known extension.</b> Cheap, and it produces the useful
 *       "we accept PDF and DOCX" message.</li>
 *   <li><b>The bytes agree.</b> A PDF starts with {@code %PDF-}; a DOCX is a ZIP
 *       archive, so it starts with {@code PK\003\004}. A file that fails this is
 *       rejected before any parser sees it.</li>
 *   <li><b>The bytes are a plausible size.</b> The servlet container already
 *       caps the upload at 10 MB, but a decompression bomb fits in that budget:
 *       a 1 MB DOCX can expand to gigabytes. The extractors get a cap on the
 *       characters they return.</li>
 * </ol>
 */
@Service
public class FileExtractionService {

    /** The container's own limit is 10 MB; this is the same number, stated here. */
    static final long MAX_UPLOAD_BYTES = 10L * 1024 * 1024;

    /** Far more than a resume holds, and small enough that a bomb cannot hurt. */
    static final int MAX_EXTRACTED_CHARS = 200_000;

    private final Map<String, FileTextExtractor> extractors;

    @Autowired
    public FileExtractionService(PdfTextExtractor pdfExtractor, DocxTextExtractor docxExtractor) {
        this.extractors = new HashMap<>();
        this.extractors.put("pdf", pdfExtractor);
        this.extractors.put("docx", docxExtractor);
        this.extractors.put("doc", docxExtractor);
    }

    public String extractText(MultipartFile file) throws IOException {
        String extension = getFileExtension(file.getOriginalFilename());
        FileTextExtractor extractor = extractors.get(extension.toLowerCase());

        if (extractor == null) {
            throw new IllegalArgumentException("Unsupported file type: " + extension);
        }

        if (file.getSize() > MAX_UPLOAD_BYTES) {
            throw new IllegalArgumentException(
                "That file is larger than the 10 MB limit. Export a smaller copy and try again.");
        }

        byte[] bytes = file.getBytes();

        if (!looksLike(extension.toLowerCase(), bytes)) {
            // Deliberately does not echo the bytes back: the message names the
            // formats, not what was actually found.
            throw new IllegalArgumentException(
                "That file's contents do not match its extension. Upload a real PDF or DOCX.");
        }

        String text = extractor.extractText(bytes, file.getOriginalFilename());

        if (text != null && text.length() > MAX_EXTRACTED_CHARS) {
            throw new IllegalArgumentException(
                "That document contains more text than a resume should. Upload the resume pages only.");
        }

        return text;
    }

    /**
     * True when the first bytes are consistent with the extension.
     *
     * <p>{@code .doc} is treated as {@code .docx} by the extractor, so it gets
     * the ZIP check. Legacy binary Word files start with {@code D0 CF 11 E0}
     * instead; they are accepted too, because refusing a format the app claims to
     * read would be worse than the check being slightly loose.
     */
    static boolean looksLike(String extension, byte[] bytes) {
        if (bytes == null || bytes.length < 4) {
            return false;
        }
        return switch (extension) {
            case "pdf" -> startsWith(bytes, 0x25, 0x50, 0x44, 0x46); // %PDF
            case "docx" -> startsWith(bytes, 0x50, 0x4B, 0x03, 0x04); // PK..
            case "doc" -> startsWith(bytes, 0x50, 0x4B, 0x03, 0x04)   // docx
                || startsWith(bytes, 0xD0, 0xCF, 0x11, 0xE0);         // legacy .doc
            default -> false;
        };
    }

    private static boolean startsWith(byte[] bytes, int... signature) {
        for (int i = 0; i < signature.length; i++) {
            if ((bytes[i] & 0xFF) != signature[i]) {
                return false;
            }
        }
        return true;
    }

    private String getFileExtension(String filename) {
        if (filename == null || filename.isEmpty()) {
            return "";
        }
        int lastDotIndex = filename.lastIndexOf('.');
        return lastDotIndex == -1 ? "" : filename.substring(lastDotIndex + 1);
    }
}
