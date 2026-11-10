package com.jobagentic.service.application;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings for the application composer.
 *
 * <p>The composer is off by default. Turning it on requires both an explicit
 * switch and a provider, so a deployment cannot start spending model money just
 * because a key happened to be present in the environment.
 */
@Data
@ConfigurationProperties(prefix = "app.composer")
public class ComposerProperties {

    private boolean enabled = false;

    /** none, openai, or a provider name a future adapter understands. */
    private String provider = "none";

    private String baseUrl = "https://api.openai.com/v1";

    private String apiKey = "";

    private String model = "gpt-4o-mini";

    private String promptVersion = "2026-11-08.1";

    private String composerVersion = "1";

    private double temperature = 0.2;

    private int maxTokens = 2500;

    private int maxPromptChars = 40000;

    private int maxResponseChars = 30000;

    private int maxQuestions = 16;

    private int maxResumeChanges = 8;

    private int maxCostCents = 10;

    /**
     * Estimated provider cost per 1,000 tokens, in millionths of a dollar.
     *
     * <p>The default, 10,000 micros ($0.01), mirrors the existing cost-cap
     * proxy. The ledger records this estimate at write time; replace it with the
     * blended provider rate when the invoice is known.
     */
    private long costPer1kTokensMicros = 10_000L;

    private int timeoutSeconds = 30;

    private boolean allowSensitiveDrafts = true;

    private boolean allowLegalDrafts = true;

    /** DESIGN_PARTNERS or ALL. Kept for the rollout gate. */
    private String rollout = "DESIGN_PARTNERS";
}
