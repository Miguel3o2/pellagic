package com.jobagentic.config;

import com.jobagentic.service.OneTimeCodeService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The production guard is what stands between a convenient default and an
 * account-forging JWT secret, so its decisions are worth pinning down.
 */
class ProductionGuardTest {

    private static final String GOOD_SECRET = "a-private-secret-of-at-least-32-bytes-long";
    private static final String POSTGRES = "jdbc:postgresql://db:5432/pelagic";
    private static final String H2_FILE = "jdbc:h2:file:./data/pelagic";

    @Test
    @DisplayName("refuses to start in production on the repository's JWT placeholder")
    void rejectsCommittedJwtSecretInProduction() {
        assertThatThrownBy(() -> guard(production(), ProductionGuard.DEV_JWT_SECRET, POSTGRES,
                "email", false).check())
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("JWT_SECRET");
    }

    @Test
    @DisplayName("refuses to start in production when the secret is too short to sign with")
    void rejectsShortJwtSecretInProduction() {
        assertThatThrownBy(() -> guard(production(), "too-short", POSTGRES, "email", false).check())
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("bytes");
    }

    @Test
    @DisplayName("refuses to start in production without a mail server, since nobody could verify")
    void rejectsConsoleDeliveryInProduction() {
        assertThatThrownBy(() -> guard(production(), GOOD_SECRET, POSTGRES, "console", false).check())
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("SPRING_MAIL_HOST");
    }

    @Test
    @DisplayName("refuses to start in production on the embedded database, which redeploys wipe")
    void rejectsEmbeddedDatabaseInProduction() {
        assertThatThrownBy(() -> guard(production(), GOOD_SECRET, H2_FILE, "email", false).check())
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("PostgreSQL");
    }

    @Test
    @DisplayName("reports every problem at once rather than one per restart")
    void reportsAllProblemsTogether() {
        assertThatThrownBy(() -> guard(production(), ProductionGuard.DEV_JWT_SECRET, H2_FILE,
                "console", false).check())
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("JWT_SECRET")
            .hasMessageContaining("SPRING_MAIL_HOST")
            .hasMessageContaining("PostgreSQL");
    }

    @Test
    @DisplayName("starts when production is properly configured")
    void acceptsAProperProductionConfiguration() {
        assertThatCode(() -> guard(production(), GOOD_SECRET, POSTGRES, "email", false).check())
            .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("local development keeps its convenient defaults")
    void allowsDevelopmentDefaults() {
        assertThatCode(() -> guard(new MockEnvironment(), ProductionGuard.DEV_JWT_SECRET, H2_FILE,
                "console", false).check())
            .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("the escape hatch is honoured when it is set deliberately")
    void honoursTheEscapeHatch() {
        assertThatCode(() -> guard(production(), ProductionGuard.DEV_JWT_SECRET, H2_FILE,
                "console", true).check())
            .doesNotThrowAnyException();
    }

    private MockEnvironment production() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        return environment;
    }

    private ProductionGuard guard(MockEnvironment environment,
                                  String jwtSecret,
                                  String datasourceUrl,
                                  String deliveryMode,
                                  boolean allowUnsafe) {
        return new ProductionGuard(environment, delivery(deliveryMode), jwtSecret, datasourceUrl,
            "https://pelagic.example", "https://pelagic.example", "no-reply@pelagic.example",
            allowUnsafe);
    }

    /** A service stub, so a mail server can be "configured" without one. */
    private OneTimeCodeService delivery(String mode) {
        return new OneTimeCodeService(null, "no-reply@pelagic.example", GOOD_SECRET) {
            @Override
            public String deliveryMode() {
                return mode;
            }
        };
    }
}
