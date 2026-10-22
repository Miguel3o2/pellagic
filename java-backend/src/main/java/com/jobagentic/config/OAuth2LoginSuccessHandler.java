package com.jobagentic.config;

import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.JWTService;
import com.jobagentic.service.OAuth2UserService;
import com.jobagentic.service.TwoFactorAuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Runs after a successful Google/GitHub login: upserts the user, then either
 * starts the email-verification step or hands the frontend a ready JWT.
 */
@Component
public class OAuth2LoginSuccessHandler implements AuthenticationSuccessHandler {

    private final OAuth2UserService oauth2UserService;
    private final TwoFactorAuthService twoFactorAuthService;
    private final UserRepository userRepository;
    private final JWTService jwtService;
    private final String frontendUrl;

    public OAuth2LoginSuccessHandler(OAuth2UserService oauth2UserService,
                                     TwoFactorAuthService twoFactorAuthService,
                                     UserRepository userRepository,
                                     JWTService jwtService,
                                     @Value("${app.frontend-url}") String frontendUrl) {
        this.oauth2UserService = oauth2UserService;
        this.twoFactorAuthService = twoFactorAuthService;
        this.userRepository = userRepository;
        this.jwtService = jwtService;
        this.frontendUrl = frontendUrl;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request,
                                        HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        OAuth2AuthenticationToken token = (OAuth2AuthenticationToken) authentication;
        String provider = token.getAuthorizedClientRegistrationId();

        User user = oauth2UserService.processOAuthUser(provider, token.getPrincipal());

        if (!user.isEmailVerified()) {
            twoFactorAuthService.generateVerificationCode(user);
            userRepository.save(user);
            response.sendRedirect(frontendUrl + "/verify?"
                + query("email", user.getEmail(), "name", user.getName()));
            return;
        }

        String jwt = jwtService.generateToken(user);

        // The token goes in the fragment, not the query string. A fragment is
        // never sent to a server, so the token cannot land in the access log,
        // the proxy log, or the Referer header of anything the page loads next —
        // which is exactly what a token in a query string does. The frontend
        // reads it from window.location.hash and clears it immediately.
        response.sendRedirect(frontendUrl + "/auth/callback#"
            + query("token", jwt, "email", user.getEmail(), "name", user.getName()));
    }

    private String query(String... keyValues) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < keyValues.length; i += 2) {
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(keyValues[i]).append('=')
              .append(URLEncoder.encode(keyValues[i + 1] == null ? "" : keyValues[i + 1], StandardCharsets.UTF_8));
        }
        return sb.toString();
    }
}
