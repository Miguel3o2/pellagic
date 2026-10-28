package com.jobagentic.service;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The AI editor is provider-agnostic: it speaks the OpenAI chat-completions
 * shape at whatever {@code openai.base-url} says. These tests stand up a tiny
 * HTTP server on the loopback interface, so both the request that leaves the
 * editor and the reply it parses can be checked without a real key.
 */
class AIResumeEditorTest {

    private static final String MODEL = "model-name";

    private HttpServer server;
    private String baseUrl;
    private final AtomicReference<Recorded> last = new AtomicReference<>();

    private record Recorded(String path, String authorization, String body) {}

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            last.set(new Recorded(
                exchange.getRequestURI().getPath(),
                exchange.getRequestHeaders().getFirst("Authorization"),
                body));
            respond(exchange, 200, "{\"choices\":[{\"message\":{\"content\":\"EDITED RESUME\"}}]}");
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    @DisplayName("nothing configured means the editor stays off")
    void offByDefault() {
        assertThat(editor("", AIResumeEditor.DEFAULT_BASE_URL).isConfigured()).isFalse();
        assertThat(editor("   ", AIResumeEditor.DEFAULT_BASE_URL).isConfigured()).isFalse();
    }

    @Test
    @DisplayName("a key alone is enough for a hosted provider")
    void keyEnablesEditor() {
        assertThat(editor("sk-test", AIResumeEditor.DEFAULT_BASE_URL).isConfigured()).isTrue();
    }

    @Test
    @DisplayName("a placeholder key does not count as configured")
    void placeholderKeyStaysOff() {
        assertThat(editor("your-openai-api-key", AIResumeEditor.DEFAULT_BASE_URL).isConfigured()).isFalse();
    }

    @Test
    @DisplayName("pointing at another endpoint is enough — a local server needs no key")
    void baseUrlEnablesEditorWithoutKey() {
        assertThat(editor("", baseUrl).isConfigured()).isTrue();
        assertThat(editor("", "http://localhost:11434/v1").isConfigured()).isTrue();
    }

    @Test
    @DisplayName("an unconfigured call fails fast and never leaves the process")
    void unconfiguredCallFailsFast() {
        AIResumeEditor editor = editor("", AIResumeEditor.DEFAULT_BASE_URL);

        assertThatThrownBy(() -> editor.suggestResumeImprovements("resume", "job"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("OPENAI_BASE_URL")
            .hasMessageContaining("OPENAI_API_KEY");

        assertThat(last.get()).isNull();
    }

    @Test
    @DisplayName("a configured editor posts to /chat/completions and returns the completion")
    void sendsRequestAndParsesCompletion() {
        String result = editor("sk-test", baseUrl).editResumeWithMissingSkills(
            "STAFF ML ENGINEER", List.of("Kubernetes", "Calibration"), "We need Kubernetes.");

        assertThat(result).isEqualTo("EDITED RESUME");

        Recorded recorded = last.get();
        assertThat(recorded).isNotNull();
        assertThat(recorded.path()).isEqualTo("/v1/chat/completions");
        assertThat(recorded.authorization()).isEqualTo("Bearer sk-test");
        assertThat(recorded.body())
            .contains("\"model\":\"model-name\"")
            .contains("Kubernetes")
            .contains("\"role\":\"system\"");
    }

    @Test
    @DisplayName("a keyless local server is called without an Authorization header")
    void keylessServerOmitsAuthorization() {
        String result = editor("", baseUrl).suggestResumeImprovements("resume text", "job text");

        assertThat(result).isEqualTo("EDITED RESUME");
        assertThat(last.get().authorization()).isNull();
    }

    @Test
    @DisplayName("a trailing slash on the base URL does not double up in the path")
    void trailingSlashIsNormalised() {
        String result = editor("sk-test", baseUrl + "/").suggestResumeImprovements("resume", "job");

        assertThat(result).isEqualTo("EDITED RESUME");
        assertThat(last.get().path()).isEqualTo("/v1/chat/completions");
    }

    @Test
    @DisplayName("the edit path asks for a deterministic answer; suggestions may vary")
    void temperatureMatchesTheTask() {
        AIResumeEditor editor = editor("sk-test", baseUrl);

        editor.editResumeWithMissingSkills("resume", List.of("Go"), "job");
        assertThat(last.get().body()).contains("\"temperature\":0.0");

        editor.suggestResumeImprovements("resume", "job");
        assertThat(last.get().body()).contains("\"temperature\":0.7");
    }

    @Test
    @DisplayName("an oversized prompt is rejected before the provider is called")
    void oversizedPromptFailsBeforeProvider() {
        AIResumeEditor editor = editor("sk-test", baseUrl);

        assertThatThrownBy(() -> editor.editResumeWithMissingSkills(
            "x".repeat(AIResumeEditor.MAX_PROMPT_CHARS), List.of("Go"), "job"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("too large");

        assertThat(last.get()).isNull();
    }

    @Test
    @DisplayName("a provider error surfaces its status and body instead of a stack trace")
    void providerErrorIsSurfaced() throws IOException {
        HttpServer failing = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        failing.createContext("/v1/chat/completions", exchange ->
            respond(exchange, 401, "{\"error\":{\"message\":\"Invalid API key\"}}"));
        failing.start();

        try {
            String url = "http://127.0.0.1:" + failing.getAddress().getPort() + "/v1";

            assertThatThrownBy(() -> editor("bad-key", url).suggestResumeImprovements("resume", "job"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("401")
                .hasMessageContaining("Invalid API key");
        } finally {
            failing.stop(0);
        }
    }

    @Test
    @DisplayName("an unexpected reply shape reports what came back")
    void unexpectedShapeIsExplained() throws IOException {
        HttpServer odd = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        odd.createContext("/v1/chat/completions", exchange ->
            respond(exchange, 200, "{\"object\":\"chat.completion\"}"));
        odd.start();

        try {
            String url = "http://127.0.0.1:" + odd.getAddress().getPort() + "/v1";

            assertThatThrownBy(() -> editor("sk-test", url).suggestResumeImprovements("resume", "job"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("No choices in response");
        } finally {
            odd.stop(0);
        }
    }

    private AIResumeEditor editor(String apiKey, String base) {
        return new AIResumeEditor(apiKey, base, MODEL);
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String body)
            throws IOException {
        byte[] payload = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, payload.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(payload);
        }
    }
}
