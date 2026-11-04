package com.jobagentic.controller;

import com.jobagentic.service.AIResumeEditor;
import com.jobagentic.service.EmailPolicy;
import com.jobagentic.service.KeywordEffectivenessService;
import com.jobagentic.service.ResumeCorpusStore;
import com.jobagentic.service.StripeBillingService;
import com.jobagentic.service.TermsPolicy;
import com.jobagentic.service.TwoFactorAuthService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Public runtime configuration for the frontend: which sign-in providers are
 * actually wired up, how verification codes are delivered, and whether the
 * opt-in AI editor has a model provider behind it.
 */
@RestController
@RequestMapping("/api/config")
public class ConfigController {

    private static final List<String> KNOWN_PROVIDERS = List.of("google", "github");

    private final ObjectProvider<ClientRegistrationRepository> registrations;
    private final TwoFactorAuthService twoFactorAuthService;
    private final AIResumeEditor aiResumeEditor;
    private final EmailPolicy emailPolicy;
    private final ResumeCorpusStore resumeCorpusStore;
    private final KeywordEffectivenessService keywordEffectivenessService;
    private final StripeBillingService stripeBillingService;
    private final TermsPolicy termsPolicy;

    public ConfigController(ObjectProvider<ClientRegistrationRepository> registrations,
                            TwoFactorAuthService twoFactorAuthService,
                            AIResumeEditor aiResumeEditor,
                            EmailPolicy emailPolicy,
                            ResumeCorpusStore resumeCorpusStore,
                            KeywordEffectivenessService keywordEffectivenessService,
                            StripeBillingService stripeBillingService,
                            TermsPolicy termsPolicy) {
        this.registrations = registrations;
        this.twoFactorAuthService = twoFactorAuthService;
        this.aiResumeEditor = aiResumeEditor;
        this.emailPolicy = emailPolicy;
        this.resumeCorpusStore = resumeCorpusStore;
        this.keywordEffectivenessService = keywordEffectivenessService;
        this.stripeBillingService = stripeBillingService;
        this.termsPolicy = termsPolicy;
    }

    @GetMapping
    public Map<String, Object> config() {
        return Map.of(
            "providers", availableProviders(),
            "codeDelivery", twoFactorAuthService.deliveryMode(),
            "aiEditor", aiResumeEditor.isConfigured(),
            // Empty means any domain is accepted; the signup page uses this to
            // say what is expected before anyone submits the form.
            "signupDomains", emailPolicy.allowedDomains(),
            // The consent checkbox is only shown when encrypted storage is
            // actually configured. The thresholds are public because the UI
            // explains what "enough evidence" means before the user opts in.
            "trainingCorpus", Map.of(
                "enabled", resumeCorpusStore.isEnabled(),
                "retentionDays", resumeCorpusStore.retentionDays(),
                "consentVersion", resumeCorpusStore.consentVersion(),
                "minSamples", keywordEffectivenessService.minSamples(),
                "minGroup", keywordEffectivenessService.minGroup(),
                "minLift", keywordEffectivenessService.minLift()
            ),
            // The pricing page only offers a checkout when the server has every
            // Stripe value it needs. A half-configured deployment says so.
            "billing", Map.of(
                "provider", "stripe",
                "enabled", stripeBillingService.isConfigured()
            ),
            // The sign-up form sends this back with the acceptance checkbox, so
            // the server can tell whether the person saw the current documents.
            "terms", Map.of("version", termsPolicy.version())
        );
    }

    private List<String> availableProviders() {
        ClientRegistrationRepository repository = registrations.getIfAvailable();
        List<String> providers = new ArrayList<>();
        if (repository == null) {
            return providers;
        }
        for (String id : KNOWN_PROVIDERS) {
            if (repository.findByRegistrationId(id) != null) {
                providers.add(id);
            }
        }
        return providers;
    }
}
