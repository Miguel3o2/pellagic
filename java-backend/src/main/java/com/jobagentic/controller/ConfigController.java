package com.jobagentic.controller;

import com.jobagentic.service.AIResumeEditor;
import com.jobagentic.service.EmailPolicy;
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

    public ConfigController(ObjectProvider<ClientRegistrationRepository> registrations,
                            TwoFactorAuthService twoFactorAuthService,
                            AIResumeEditor aiResumeEditor,
                            EmailPolicy emailPolicy) {
        this.registrations = registrations;
        this.twoFactorAuthService = twoFactorAuthService;
        this.aiResumeEditor = aiResumeEditor;
        this.emailPolicy = emailPolicy;
    }

    @GetMapping
    public Map<String, Object> config() {
        return Map.of(
            "providers", availableProviders(),
            "codeDelivery", twoFactorAuthService.deliveryMode(),
            "aiEditor", aiResumeEditor.isConfigured(),
            // Empty means any domain is accepted; the signup page uses this to
            // say what is expected before anyone submits the form.
            "signupDomains", emailPolicy.allowedDomains()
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
