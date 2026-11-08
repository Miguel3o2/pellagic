package com.jobagentic.service.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class SubmitPolicyTest {

    private final SubmitPolicy policy = new SubmitPolicy();
    private final SubmitRequest safe = SubmitRequest.safe(
        "https://jobs.lever.co/acme/123", Set.of("lever.co"));

    @Test
    @DisplayName("a packet with every condition green may auto-submit")
    void allowsSafePacket() {
        SubmitDecision decision = policy.evaluate(safe);

        assertThat(decision.allowed()).isTrue();
        assertThat(decision.reasons()).isEmpty();
    }

    @Test
    @DisplayName("auto-submit off refuses even when everything else is green")
    void refusesWhenAutoSubmitIsOff() {
        assertRefused(safe.toBuilder().autoSubmitEnabled(false).build(), "auto-submit is off");
    }

    @Test
    @DisplayName("a site outside the allowlist refuses")
    void refusesUnknownSite() {
        assertRefused(safe.toBuilder().site("https://evil.example/apply").build(),
            "site is not on the allowlist");
    }

    @Test
    @DisplayName("an empty allowlist refuses")
    void refusesEmptyAllowlist() {
        assertRefused(safe.toBuilder().allowlist(Set.of()).build(), "site is not on the allowlist");
    }

    @Test
    @DisplayName("a blocking flag refuses")
    void refusesBlockingFlag() {
        assertRefused(safe.toBuilder().blockingFlags(java.util.List.of("unsupported_claim")).build(),
            "blocking flags");
    }

    @Test
    @DisplayName("unconfirmed sensitive or legal items refuse")
    void refusesUnconfirmedSensitiveLegal() {
        assertRefused(safe.toBuilder().sensitiveOrLegalUnconfirmed(true).build(),
            "sensitive or legal items are not confirmed");
    }

    @Test
    @DisplayName("a legal attestation is never auto-checked")
    void refusesAutoCheckedLegalAttestation() {
        assertRefused(safe.toBuilder().legalAttestationAutoChecked(true).build(),
            "legal attestation was auto-checked");
    }

    @Test
    @DisplayName("an unknown required question refuses")
    void refusesUnknownRequiredQuestion() {
        assertRefused(safe.toBuilder().unknownRequiredQuestion(true).build(),
            "unknown required question");
    }

    @Test
    @DisplayName("an unaccepted bracketed addition refuses")
    void refusesUnacceptedBracketedAddition() {
        assertRefused(safe.toBuilder().unacceptedBracketedAddition(true).build(),
            "unaccepted bracketed addition");
    }

    @Test
    @DisplayName("a CAPTCHA refuses")
    void refusesCaptcha() {
        assertRefused(safe.toBuilder().captcha(true).build(), "CAPTCHA");
    }

    @Test
    @DisplayName("a multi-step form refuses")
    void refusesMultiStep() {
        assertRefused(safe.toBuilder().multiStep(true).build(), "multi-step");
    }

    @Test
    @DisplayName("a login wall refuses")
    void refusesLoginWall() {
        assertRefused(safe.toBuilder().loginWall(true).build(), "login wall");
    }

    @Test
    @DisplayName("a packet hash mismatch refuses")
    void refusesHashMismatch() {
        assertRefused(safe.toBuilder().packetHashMatches(false).build(), "packet hash");
    }

    @Test
    @DisplayName("a cost-cap breach refuses")
    void refusesCostCapBreach() {
        assertRefused(safe.toBuilder().modelWithinCostCap(false).build(), "cost cap");
    }

    @Test
    @DisplayName("a failed model call refuses")
    void refusesModelFailure() {
        assertRefused(safe.toBuilder().modelSucceeded(false).build(), "model call did not succeed");
    }

    @Test
    @DisplayName("a form without a resume upload refuses")
    void refusesNoResumeUpload() {
        assertRefused(safe.toBuilder().resumeUploadSupported(false).build(), "resume upload");
    }

    @Test
    @DisplayName("a form that is not single-page refuses")
    void refusesNonSinglePage() {
        assertRefused(safe.toBuilder().singlePageForm(false).build(), "single-page");
    }

    @Test
    @DisplayName("a null request refuses rather than throwing")
    void refusesNullRequest() {
        SubmitDecision decision = policy.evaluate(null);

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reasons()).contains("no submit request");
    }

    private void assertRefused(SubmitRequest request, String reasonFragment) {
        SubmitDecision decision = policy.evaluate(request);
        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reasons())
            .anySatisfy(reason -> assertThat(reason).contains(reasonFragment));
    }
}
