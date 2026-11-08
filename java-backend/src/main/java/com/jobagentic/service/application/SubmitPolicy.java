package com.jobagentic.service.application;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Decides whether a composed packet may be sent without a person looking at it.
 *
 * <p>This is the second gate, not a replacement for review. Every condition has
 * to pass; one refusal reason is enough to put the task back in
 * {@code PENDING_APPROVAL}. Legal attestations are never auto-checked, even
 * when every other condition is green.
 */
public final class SubmitPolicy {

    public SubmitDecision evaluate(SubmitRequest request) {
        if (request == null) {
            return SubmitDecision.denied("no submit request");
        }

        List<String> reasons = new ArrayList<>();
        if (!request.isAutoSubmitEnabled()) {
            reasons.add("auto-submit is off");
        }
        if (!allowedSite(request.getSite(), request.getAllowlist())) {
            reasons.add("site is not on the allowlist");
        }
        List<String> flags = request.getBlockingFlags() == null ? List.of() : request.getBlockingFlags();
        if (!flags.isEmpty()) {
            reasons.add("packet has blocking flags: " + String.join(", ", flags));
        }
        if (request.isSensitiveOrLegalUnconfirmed()) {
            reasons.add("sensitive or legal items are not confirmed");
        }
        if (request.isLegalAttestationAutoChecked()) {
            reasons.add("a legal attestation was auto-checked");
        }
        if (request.isUnknownRequiredQuestion()) {
            reasons.add("an unknown required question is unanswered");
        }
        if (request.isUnacceptedBracketedAddition()) {
            reasons.add("the resume contains an unaccepted bracketed addition");
        }
        if (!request.isSinglePageForm()) {
            reasons.add("the form is not a single-page form");
        }
        if (!request.isResumeUploadSupported()) {
            reasons.add("the form does not support a resume upload");
        }
        if (request.isCaptcha()) {
            reasons.add("a CAPTCHA is present");
        }
        if (request.isMultiStep()) {
            reasons.add("the form is multi-step");
        }
        if (request.isLoginWall()) {
            reasons.add("a login wall is present");
        }
        if (!request.isPacketHashMatches()) {
            reasons.add("the packet hash does not match the approved packet");
        }
        if (!request.isModelWithinCostCap()) {
            reasons.add("the model call exceeded the cost cap");
        }
        if (!request.isModelSucceeded()) {
            reasons.add("the model call did not succeed");
        }

        return reasons.isEmpty() ? SubmitDecision.permit() : SubmitDecision.denied(reasons);
    }

    private static boolean allowedSite(String site, Set<String> allowlist) {
        String host = host(site);
        if (host.isBlank() || allowlist == null || allowlist.isEmpty()) {
            return false;
        }
        for (String entry : allowlist) {
            String allowed = host(entry);
            if (allowed.isBlank()) {
                continue;
            }
            if (host.equals(allowed) || host.endsWith("." + allowed)) {
                return true;
            }
        }
        return false;
    }

    private static String host(String value) {
        if (value == null) {
            return "";
        }
        String text = value.strip().toLowerCase(Locale.ROOT);
        if (text.isEmpty()) {
            return "";
        }
        try {
            if (text.contains("://")) {
                String host = URI.create(text).getHost();
                return host == null ? "" : host.toLowerCase(Locale.ROOT).replaceFirst("^www\\.", "");
            }
        } catch (IllegalArgumentException ignored) {
            // Fall through to the host-like parser below.
        }
        int slash = text.indexOf('/');
        if (slash >= 0) {
            text = text.substring(0, slash);
        }
        int colon = text.indexOf(':');
        if (colon >= 0) {
            text = text.substring(0, colon);
        }
        return text.replaceFirst("^www\\.", "");
    }
}
