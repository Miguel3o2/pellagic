package com.jobagentic.util;

import org.springframework.http.ContentDisposition;

import java.nio.charset.StandardCharsets;

/**
 * Turns a caller-supplied resume name into a safe {@code Content-Disposition}.
 *
 * <p>The name comes from a request body, so it is attacker-controlled. Two
 * things had to be fixed:
 *
 * <ul>
 *   <li><b>Wrong disposition type.</b> {@code setContentDispositionFormData}
 *       emits {@code form-data; name="attachment"; filename="..."}, which is a
 *       multipart part header, not a download. Browsers ignored it and rendered
 *       the PDF in place; the file was never offered as a download.</li>
 *   <li><b>Unescaped quotes.</b> A name containing {@code "} broke out of the
 *       quoted string — {@code filename="evil"name.txt"} — and a name containing
 *       a newline was a header-injection attempt. Tomcat rejects raw CR/LF, which
 *       is why the probe returned 400 rather than a forged header, but relying on
 *       a container-level rejection for a value this code writes is not a design.</li>
 * </ul>
 *
 * <p>The fix is to build the header through Spring's own builder, which
 * percent-escapes the quoted form and adds an RFC 5987 {@code filename*} for
 * non-ASCII, and to strip everything that is not safe in a filename first.
 */
public final class DownloadNames {

    private DownloadNames() {
    }

    /**
     * A name that is safe to put in a header: no path separators, no control
     * characters, no quotes, and never empty. The extension is kept if the
     * caller supplied one, and replaced with {@code fallbackExtension} if not.
     */
    public static String safe(String requested, String fallbackBase, String fallbackExtension) {
        String base = requested == null ? "" : requested.trim();

        // Anything up to the last separator was never part of the name.
        int slash = Math.max(base.lastIndexOf('/'), base.lastIndexOf('\\'));
        if (slash >= 0) {
            base = base.substring(slash + 1);
        }

        // Drop control characters (including CR and LF) and the characters that
        // would terminate or escape the quoted header value.
        base = base.replaceAll("[\\p{Cntrl}\"<>|:*?]", "").trim();

        if (base.isEmpty() || base.equals(".") || base.equals("..")) {
            base = fallbackBase;
        }

        String lower = base.toLowerCase();
        if (lower.endsWith(fallbackExtension)) {
            return base;
        }
        int dot = base.lastIndexOf('.');
        if (dot > 0) {
            base = base.substring(0, dot);
        }
        return base + fallbackExtension;
    }

    /** An attachment header for the given already-sanitised name. */
    public static ContentDisposition attachment(String safeName) {
        return ContentDisposition.attachment()
            .filename(safeName, StandardCharsets.UTF_8)
            .build();
    }
}
