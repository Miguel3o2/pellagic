package com.jobagentic.service;

import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

@Service
public class OAuth2UserService {

    private final UserRepository userRepository;
    private final TermsPolicy termsPolicy;

    public OAuth2UserService(UserRepository userRepository, TermsPolicy termsPolicy) {
        this.userRepository = userRepository;
        this.termsPolicy = termsPolicy;
    }

    @Transactional
    public User processOAuthUser(String provider, OAuth2User oAuth2User) {
        Map<String, Object> attributes = oAuth2User.getAttributes();

        String email = extractEmail(provider, attributes);
        String name = extractName(provider, attributes);
        String providerId = extractProviderId(provider, attributes);
        String avatarUrl = extractAvatarUrl(provider, attributes);

        // GitHub hides private emails; fall back to a stable local address so the
        // account can still be created and verified through the console code.
        if (email == null || email.isBlank()) {
            email = providerId + "@" + provider.toLowerCase() + ".local";
        }
        email = email.trim().toLowerCase();

        Optional<User> existingUser = findExisting(email, provider, providerId);

        if (existingUser.isPresent()) {
            User user = existingUser.get();
            user.setName(name);
            user.setAvatarUrl(avatarUrl);
            user.setLastLoginAt(LocalDateTime.now());
            return userRepository.save(user);
        }

        // The sign-in page carries "By continuing you agree to the Terms and
        // Privacy Policy" next to the provider buttons. Clicking one is the
        // acceptance, and this records which version was on screen.
        User newUser = User.builder()
            .email(email)
            .name(name)
            .provider(provider)
            .providerId(providerId)
            .avatarUrl(avatarUrl)
            .emailVerified(false) // Will require 2FA verification
            .termsVersion(termsPolicy.version())
            .termsAcceptedAt(LocalDateTime.now())
            .build();

        return userRepository.save(newUser);
    }

    /** Match on email first so a local account is adopted by the social provider. */
    private Optional<User> findExisting(String email, String provider, String providerId) {
        Optional<User> byEmail = userRepository.findByEmailIgnoreCase(email);
        if (byEmail.isPresent()) {
            return byEmail;
        }
        return userRepository.findByProviderAndProviderId(provider, providerId);
    }

    private String extractEmail(String provider, Map<String, Object> attributes) {
        return switch (provider.toUpperCase()) {
            case "GOOGLE" -> (String) attributes.get("email");
            case "GITHUB" -> (String) attributes.get("email");
            default -> null;
        };
    }

    private String extractName(String provider, Map<String, Object> attributes) {
        return switch (provider.toUpperCase()) {
            case "GOOGLE" -> (String) attributes.get("name");
            case "GITHUB" -> (String) attributes.get("name");
            default -> null;
        };
    }

    private String extractProviderId(String provider, Map<String, Object> attributes) {
        return switch (provider.toUpperCase()) {
            case "GOOGLE" -> (String) attributes.get("sub");
            case "GITHUB" -> String.valueOf(attributes.get("id"));
            default -> null;
        };
    }

    private String extractAvatarUrl(String provider, Map<String, Object> attributes) {
        return switch (provider.toUpperCase()) {
            case "GOOGLE" -> (String) attributes.get("picture");
            case "GITHUB" -> (String) attributes.get("avatar_url");
            default -> null;
        };
    }
}
