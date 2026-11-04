package com.jobagentic.service;

import com.jobagentic.model.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * The Terms of Service and Privacy Policy version a sign-up is agreeing to.
 *
 * <p>The version is configuration, not a constant in the page: publishing a
 * changed document means bumping one value, and the sign-up request then has to
 * name the version it displayed. A stale browser tab is refused rather than
 * recording agreement to a document the person never saw.
 */
@Component
public class TermsPolicy {

    private final String version;

    public TermsPolicy(@Value("${app.terms.version:2026-11-05}") String version) {
        this.version = version == null ? "" : version.trim();
    }

    public String version() {
        return version;
    }

    /** True when the browser submitted the version the server currently serves. */
    public boolean isCurrent(String candidate) {
        return !version.isEmpty() && version.equals(candidate == null ? null : candidate.trim());
    }

    /**
     * Records acceptance on the row. The timestamp is the server's clock, not
     * the browser's, so a client cannot backdate what it agreed to.
     */
    public void record(User user) {
        user.setTermsVersion(version);
        user.setTermsAcceptedAt(LocalDateTime.now());
    }
}
