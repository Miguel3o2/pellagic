package com.jobagentic.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /**
     * Endpoints that require a valid JWT. The account routes live under
     * /api/auth, which is otherwise public, so this list is matched first.
     */
    private static final String[] SECURED_ENDPOINTS = {
        "/api/auth/me", "/api/auth/profile", "/api/auth/password", "/api/auth/account",
        "/api/auth/account/export",
        "/api/auth/email/change", "/api/auth/email/change/confirm",
        "/api/evaluate", "/api/evaluate/file", "/api/extract-text", "/api/edit-resume",
        "/api/edit-resume/auto", "/api/edit-resume/feedback", "/api/generate-pdf", "/api/generate-docx",
        "/api/improve-suggestions",
        // Both of these read the person's own resume and report, so neither is
        // public, even though neither writes anything.
        "/api/cover-letter", "/api/interview-prep",
        // The tracker is one person's own applications, so the whole subtree is
        // private rather than pattern-matched endpoint by endpoint.
        "/api/tracker", "/api/tracker/**",
        // The plan is that person's own pipeline, so the whole subtree is private
        // for the same reason. Naming it here rather than leaning on the
        // controller's own check keeps the rule in one place: a route added under
        // /api/pipeline later is private because of where it lives, not because
        // whoever added it remembered to guard it.
        "/api/pipeline", "/api/pipeline/**",
        // The resume is the most personal document the product holds, and an
        // agent reads it on the owner's behalf. The subtree is private for the
        // same reason as the two above.
        "/api/resumes", "/api/resumes/**",
        // Applications carry a frozen copy of that resume and the record of
        // what was sent. Private for the same reason, whole subtree.
        "/api/applications", "/api/applications/**",
        // The entitlement and the automation queue are the account's own:
        // what it may spend, and what is waiting to be sent on its behalf.
        "/api/subscription", "/api/subscription/**",
        "/api/automation", "/api/automation/**",
        // Checkout and the customer portal are authenticated; the webhook is
        // matched as public above because Stripe authenticates it by signature.
        "/api/billing", "/api/billing/**",
        // The answers a form filler may repeat. Personal by definition, even
        // though none of it is a credential.
        "/api/application-profile", "/api/application-profile/**",
        // The postings are public, but the feed is this deployment's cache and
        // the decisions about it are personal. The whole subtree is private.
        "/api/sourcing", "/api/sourcing/**",
        // Saved views are the account's own. The digest's unsubscribe link is
        // matched as public above because it arrives from a mail client and
        // carries a random capability token instead of a session.
        "/api/saved-searches", "/api/saved-searches/**"
    };

    private final OAuth2LoginSuccessHandler oAuth2LoginSuccessHandler;
    private final ObjectProvider<ClientRegistrationRepository> clientRegistrationRepository;
    private final String frontendUrl;
    private final List<String> allowedOrigins;

    public SecurityConfig(OAuth2LoginSuccessHandler oAuth2LoginSuccessHandler,
                          ObjectProvider<ClientRegistrationRepository> clientRegistrationRepository,
                          @Value("${app.frontend-url}") String frontendUrl,
                          @Value("${app.allowed-origins}") String allowedOrigins) {
        this.oAuth2LoginSuccessHandler = oAuth2LoginSuccessHandler;
        this.clientRegistrationRepository = clientRegistrationRepository;
        this.frontendUrl = frontendUrl;
        this.allowedOrigins = Arrays.stream(allowedOrigins.split(","))
            .map(String::trim)
            .filter(origin -> !origin.isEmpty())
            .toList();
    }

    /**
     * The API. Stateless in the strict sense: no session is created, none is
     * read, and a cookie can stand in for nothing.
     *
     * <p>This is a separate chain from the pages below because the two have
     * opposite needs, and one policy cannot be both. The API authenticates from
     * the Authorization header on every request. The pages and the OAuth2
     * handshake need a short-lived session to carry the authorization request
     * across the redirect to the provider.
     *
     * <p>Mixing them was not harmless. A JWT-authenticated call would leave an
     * authenticated session behind, and that session would then authenticate
     * later calls on its own — with no token. A password change retires tokens,
     * but it cannot retire a session that never carried one, so the browser that
     * was supposed to be signed out stayed signed in. Keeping the API stateless
     * is what makes "changing the password ends every other session" true rather
     * than merely stated.
     */
    @Bean
    @Order(1)
    public SecurityFilterChain apiSecurityFilterChain(HttpSecurity http,
                                                     JWTAuthenticationFilter jwtAuthenticationFilter) throws Exception {
        http
            .securityMatcher("/api/**")
            .csrf(csrf -> csrf.disable())
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                // Matched in order, and the first match wins — the secured
                // account routes must be listed before the public /api/auth/**.
                // Stripe cannot carry a JWT; this route verifies its signature
                // over the raw body instead.
                .requestMatchers("/api/billing/webhook").permitAll()
                // The digest's unsubscribe link is clicked in a mail client, which
                // has no session. Its random token is the capability, and the route
                // can only stop one saved search's email.
                .requestMatchers("/api/saved-searches/digest/unsubscribe").permitAll()
                .requestMatchers(SECURED_ENDPOINTS).authenticated()
                .requestMatchers("/api/auth/**", "/api/config", "/api/health", "/api/health/**").permitAll()
                .anyRequest().permitAll()
            )
            .exceptionHandling(ex -> ex.authenticationEntryPoint(this::writeUnauthorized))
            .addFilterBefore(jwtAuthenticationFilter,
                org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter.class);

        applyBrowserHardening(http);
        return http.build();
    }

    /**
     * Headers that constrain what a browser is allowed to do with a response.
     *
     * <p>Applied to both chains because they are the same site: the API answers
     * JSON and the page chain answers HTML, and a policy that covered only one
     * would leave the other free to be framed or to load script from anywhere.
     *
     * <p>The content security policy is the interesting one. It names the only
     * origins this app actually uses — itself, plus Google Fonts for the two
     * stylesheet/font hosts linked in {@code index.html} — and allows inline
     * styles because the interface positions things with React's {@code style}
     * prop. It allows no inline or remote script at all, so an injected
     * {@code <script>} has nothing to run under.
     */
    private void applyBrowserHardening(HttpSecurity http) throws Exception {
        http.headers(headers -> {
            headers.contentSecurityPolicy(csp -> csp.policyDirectives(
                "default-src 'self'; "
                    + "script-src 'self'; "
                    + "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; "
                    + "font-src 'self' https://fonts.gstatic.com; "
                    + "img-src 'self' data:; "
                    // PostHog Cloud ingestion, when VITE_POSTHOG_KEY is set. A
                    // self-hosted or proxy endpoint needs its own origin here;
                    // the wildcard covers the US and EU Cloud hosts.
                    + "connect-src 'self' https://*.posthog.com; "
                    + "object-src 'none'; "
                    + "base-uri 'self'; "
                    + "form-action 'self'; "
                    + "frame-ancestors 'none'"));
            // Nothing here should ever be embedded. frame-ancestors above is the
            // modern control; this is the one older browsers read.
            headers.frameOptions(frame -> frame.deny());
            headers.referrerPolicy(referrer -> referrer.policy(
                org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter
                    .ReferrerPolicy.NO_REFERRER));
            // HSTS is only meaningful over TLS, and only safe to send there: a
            // browser that received it over plain HTTP could be locked out of a
            // host it can only reach that way. Secure requests are recognised
            // from X-Forwarded-Proto when forwarded headers are trusted.
            headers.httpStrictTransportSecurity(hsts -> hsts
                .includeSubDomains(true)
                .preload(false)
                .maxAgeInSeconds(31_536_000));
            headers.crossOriginOpenerPolicy(coop -> coop.policy(
                org.springframework.security.web.header.writers.CrossOriginOpenerPolicyHeaderWriter
                    .CrossOriginOpenerPolicy.SAME_ORIGIN));
            headers.permissionsPolicy(permissions -> permissions.policy(
                "camera=(), microphone=(), geolocation=(), payment=(), usb=()"));
        });
    }

    /**
     * Everything else: the static site, and the social sign-in dance.
     *
     * <p>The session here exists to remember where the provider sent us back to.
     * It deliberately carries no authentication — the callback ends by handing the
     * browser a JWT, and from then on the API chain answers on the token alone.
     */
    @Bean
    @Order(2)
    public SecurityFilterChain pageSecurityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable())
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/oauth2/**", "/login/oauth2/**").permitAll()
                .anyRequest().permitAll()
            )
            .exceptionHandling(ex -> ex.authenticationEntryPoint((request, response, authException) ->
                response.sendRedirect(frontendUrl + "/login")));

        // Social sign-in is only wired up when provider credentials are configured.
        if (clientRegistrationRepository.getIfAvailable() != null) {
            http.oauth2Login(oauth2 -> oauth2
                .successHandler(oAuth2LoginSuccessHandler)
                .failureHandler((request, response, exception) ->
                    response.sendRedirect(frontendUrl + "/login?error=oauth_failed")));
        }

        applyBrowserHardening(http);
        return http.build();
    }

    private void writeUnauthorized(HttpServletRequest request,
                                   HttpServletResponse response,
                                   AuthenticationException authException)
        throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(
            "{\"error\":\"Unauthorized\",\"message\":\"Authentication required\",\"status\":401}");
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        // 12 rounds, up from the library's default of 10. That is four times the
        // work for an attacker with a copy of the table, and roughly 50 ms for a
        // sign-in, which no one notices.
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(allowedOrigins);
        // The browser executor is a first-class client, and its fetch carries an
        // origin like `chrome-extension://<id>`, which matches no site origin.
        // The API is bearer-token authenticated, so CORS is not what protects
        // the data; refusing the extension origin would only stop the executor.
        // The id is assigned at install time, hence a pattern.
        configuration.setAllowedOriginPatterns(List.of("chrome-extension://*"));
        // PATCH belongs here with the rest. It was missing, and because the
        // browser sends an Origin header on same-origin PATCH too, the omission
        // surfaced as a flat 403 from the CORS filter rather than from
        // authorization — the kind of failure that looks like a permissions bug
        // and is not one.
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS"));
        // Named headers rather than "*". A wildcard is answered with a wildcard
        // even when credentials are allowed, which browsers then refuse — so it
        // never worked the way it looked, and it would have permitted any
        // caller-invented header through a preflight.
        configuration.setAllowedHeaders(List.of(
            "Authorization", "Content-Type", "Accept", "Origin",
            "X-Requested-With", "Cache-Control", "Pragma"));
        configuration.setExposedHeaders(List.of("Content-Disposition"));
        configuration.setAllowCredentials(true);
        // One hour. The preflight answer is a policy statement, not data, so it
        // can be cached; without this every PATCH re-asks.
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
