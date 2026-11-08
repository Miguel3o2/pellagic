package com.jobagentic.service.application;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.util.List;
import java.util.Set;

/**
 * The facts the submit policy is allowed to consider.
 *
 * <p>The defaults are deliberately conservative. A caller that forgets to set a
 * condition does not get an automatic submission; it gets a refusal.
 */
@Getter
@Builder(toBuilder = true)
@AllArgsConstructor
public class SubmitRequest {

    private final boolean autoSubmitEnabled;
    private final String site;
    @Builder.Default private final Set<String> allowlist = Set.of();
    @Builder.Default private final List<String> blockingFlags = List.of();
    private final boolean sensitiveOrLegalUnconfirmed;
    private final boolean legalAttestationAutoChecked;
    private final boolean unknownRequiredQuestion;
    private final boolean unacceptedBracketedAddition;
    private final boolean singlePageForm;
    private final boolean resumeUploadSupported;
    private final boolean captcha;
    private final boolean multiStep;
    private final boolean loginWall;
    private final boolean packetHashMatches;
    private final boolean modelWithinCostCap;
    private final boolean modelSucceeded;

    /**
     * A request with every positive condition set and every negative condition
     * clear. Tests and the composer start here and turn one condition at a time.
     */
    public static SubmitRequest safe(String site, Set<String> allowlist) {
        return SubmitRequest.builder()
            .autoSubmitEnabled(true)
            .site(site)
            .allowlist(allowlist == null ? Set.of() : Set.copyOf(allowlist))
            .singlePageForm(true)
            .resumeUploadSupported(true)
            .packetHashMatches(true)
            .modelWithinCostCap(true)
            .modelSucceeded(true)
            .build();
    }
}
