package com.jobagentic.config;

import com.jobagentic.service.OneTimeCodeService;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Startup checks for a real deployment.
 *
 * <p>Development is allowed to run on convenient defaults. Production is not:
 * a JWT secret that lives in the repository lets anyone mint a token for any
 * account; an embedded database on a container host silently discards every
 * account on redeploy; and console-only verification codes mean nobody can
 * finish signing up at all.
 *
 * <p>Under the {@code prod} profile those are refused at startup, where the
 * mistake is obvious and cheap, instead of being discovered by users later.
 * Outside it, the same findings are logged as warnings so local development
 * keeps working.
 */
@Component
public class ProductionGuard {

    private static final Logger logger = LoggerFactory.getLogger(ProductionGuard.class);

    /** The placeholder that is committed to the repository, and therefore public. */
    static final String DEV_JWT_SECRET = "dev-only-insecure-secret-change-me-1234567890";

    /** HMAC-SHA256 keys shorter than this are not worth protecting data with. */
    private static final int MIN_SECRET_BYTES = 32;

    private final Environment environment;
    private final String activeProfiles;
    private final OneTimeCodeService codeService;
    private final String jwtSecret;
    private final String datasourceUrl;
    private final String frontendUrl;
    private final List<String> allowedOrigins;
    private final String mailFrom;
    private final boolean allowUnsafe;

    public ProductionGuard(Environment environment,
                           OneTimeCodeService codeService,
                           @Value("${jwt.secret}") String jwtSecret,
                           @Value("${spring.datasource.url}") String datasourceUrl,
                           @Value("${app.frontend-url}") String frontendUrl,
                           @Value("${app.allowed-origins}") String allowedOrigins,
                           @Value("${app.mail.from}") String mailFrom,
                           @Value("${app.allow-unsafe-production:false}") boolean allowUnsafe) {
        this.environment = environment;
        this.activeProfiles = String.join(",", Arrays.asList(environment.getActiveProfiles()));
        this.codeService = codeService;
        this.jwtSecret = jwtSecret;
        this.datasourceUrl = datasourceUrl;
        this.frontendUrl = frontendUrl;
        this.allowedOrigins = Arrays.stream(allowedOrigins.split(","))
            .map(String::trim)
            .filter(origin -> !origin.isEmpty())
            .toList();
        this.mailFrom = mailFrom == null ? "" : mailFrom.trim();
        this.allowUnsafe = allowUnsafe;
    }

    @PostConstruct
    void check() {
        // Tests run on throwaway in-memory resources; warnings would only be noise.
        if (activeProfiles.contains("test")) {
            return;
        }

        boolean production = activeProfiles.contains("prod");
        List<String> blockers = blockers();
        List<String> warnings = warnings();

        for (String warning : warnings) {
            logger.warn("Configuration warning: {}", warning);
        }

        if (!production) {
            for (String blocker : blockers) {
                logger.warn("Not production-safe (expected during local development): {}", blocker);
            }
            return;
        }

        if (blockers.isEmpty()) {
            logger.info("Production configuration checks passed.");
            return;
        }

        if (allowUnsafe) {
            logger.warn("APP_ALLOW_UNSAFE_PRODUCTION=true — starting anyway despite {} problem(s):",
                blockers.size());
            for (String blocker : blockers) {
                logger.warn("  - {}", blocker);
            }
            return;
        }

        throw new IllegalStateException(
            "Refusing to start with the 'prod' profile:\n  - "
                + String.join("\n  - ", blockers)
                + "\n\nFix the above, or set APP_ALLOW_UNSAFE_PRODUCTION=true to start anyway.");
    }

    /** Problems that are fatal in production. */
    private List<String> blockers() {
        List<String> blockers = new ArrayList<>();

        if (DEV_JWT_SECRET.equals(jwtSecret)) {
            blockers.add("JWT_SECRET is still the placeholder committed to the repository, so anyone "
                + "with the source can forge a token for any account. Set JWT_SECRET to a private "
                + "random value.");
        } else if (jwtSecret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            blockers.add("JWT_SECRET is only " + jwtSecret.getBytes(StandardCharsets.UTF_8).length
                + " bytes. Use at least " + MIN_SECRET_BYTES + ".");
        }

        if ("console".equals(codeService.deliveryMode())) {
            blockers.add("No mail provider is configured, so verification codes are written only to the "
                + "server log and no real user can finish signing up. Set MAIL_PROVIDER with "
                + "SENDGRID_API_KEY or POSTMARK_SERVER_TOKEN, or set SPRING_MAIL_HOST, "
                + "SPRING_MAIL_PORT, SPRING_MAIL_USERNAME and SPRING_MAIL_PASSWORD.");
        }

        if (datasourceUrl.startsWith("jdbc:h2:")) {
            blockers.add("The datasource is the embedded H2 file (" + datasourceUrl + "). Container "
                + "hosts usually hand the process an ephemeral filesystem, so every redeploy would "
                + "discard the accounts. Point SPRING_DATASOURCE_URL at PostgreSQL.");
        }

        return blockers;
    }

    /** Misconfigurations worth saying out loud, but not worth refusing to boot for. */
    private List<String> warnings() {
        List<String> warnings = new ArrayList<>();

        boolean localhost = allowedOrigins.stream().anyMatch(origin -> origin.contains("localhost"))
            || frontendUrl.contains("localhost");
        if (localhost) {
            warnings.add("APP_ALLOWED_ORIGINS/APP_FRONTEND_URL still point at localhost, so the real "
                + "site will be blocked by CORS and OAuth will redirect to the wrong place.");
        }

        if (mailFrom.isBlank() || mailFrom.toLowerCase(Locale.ROOT).endsWith("@pelagic.local")) {
            warnings.add("MAIL_FROM is unset or still the local default, so a hosted provider will "
                + "reject the sender. Set it to a verified address on the sending domain.");
        }

        boolean trainingCorpusEnabled = Boolean.parseBoolean(
            environment.getProperty("app.training.corpus.enabled", "false"));
        String trainingCorpusKey = environment.getProperty("app.training.corpus.key", "");
        if (trainingCorpusEnabled && (trainingCorpusKey == null || trainingCorpusKey.isBlank())) {
            warnings.add("TRAINING_CORPUS_ENABLED is true but TRAINING_CORPUS_KEY is unset. "
                + "Consented resume storage will stay disabled rather than write plaintext.");
        }

        return warnings;
    }
}
