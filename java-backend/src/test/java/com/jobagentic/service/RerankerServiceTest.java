package com.jobagentic.service;

import com.jobagentic.model.EvaluationReport;
import com.jobagentic.model.JobPosting;
import com.jobagentic.model.RerankerSignal;
import com.jobagentic.model.Verdict;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The sidecar is optional and must never make a deterministic report fail.
 * These tests use a loopback HTTP server so the request shape, the bearer
 * token, malformed replies and the size guard are all checked without a model.
 */
class RerankerServiceTest {

    private HttpServer server;
    private String baseUrl;
    private final AtomicReference<String> reply = new AtomicReference<>();
    private final AtomicInteger status = new AtomicInteger(200);
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<Recorded> last = new AtomicReference<>();

    private record Recorded(String method, String path, String authorization, String body) {}

    @BeforeEach
    void startServer() throws IOException {
        reply.set("{\"score\":73.4,\"verdict\":\"good\",\"model\":\"pelagic-reranker\"}");
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/score", exchange -> {
            calls.incrementAndGet();
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            last.set(new Recorded(
                exchange.getRequestMethod(),
                exchange.getRequestURI().getPath(),
                exchange.getRequestHeaders().getFirst("Authorization"),
                body));
            respond(exchange, status.get(), reply.get());
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("disabled service never calls the sidecar")
    void disabledServiceIsANoOp() {
        RerankerService service = service(false, 40_000);

        assertThat(service.isConfigured()).isFalse();
        assertThat(service.score("resume", "job")).isEmpty();
        assertThat(calls).hasValue(0);
    }

    @Test
    @DisplayName("a valid reply becomes an advisory signal and carries the bearer token")
    void successfulReplyIsParsed() {
        RerankerService service = service(true, 40_000);

        Optional<RerankerSignal> signal = service.score("resume text", "job text");

        assertThat(signal).isPresent();
        assertThat(signal.get().getScore()).isEqualTo(73);
        assertThat(signal.get().getVerdict()).isEqualTo(Verdict.GOOD);
        assertThat(signal.get().getModel()).isEqualTo("pelagic-reranker");
        assertThat(signal.get().getNote()).contains("deterministic");
        assertThat(calls).hasValue(1);
        assertThat(last.get().method()).isEqualTo("POST");
        assertThat(last.get().path()).isEqualTo("/score");
        assertThat(last.get().authorization()).isEqualTo("Bearer secret");
        assertThat(last.get().body()).contains("\"resume\":\"resume text\"");
        assertThat(last.get().body()).contains("\"job_text\":\"job text\"");
    }

    @Test
    @DisplayName("enrichment leaves the deterministic score and verdict untouched")
    void enrichOnlyAddsTheSignal() {
        RerankerService service = service(true, 40_000);
        EvaluationReport report = EvaluationReport.builder()
            .overall(70)
            .verdict(Verdict.GOOD)
            .build();
        JobPosting job = JobPosting.builder()
            .title("Backend Engineer")
            .company("Example")
            .location("Remote")
            .seniority("Senior")
            .domain("Platform")
            .description("Build reliable services.")
            .build();

        service.enrich(report, "resume text", job);

        assertThat(report.getReranker()).isNotNull();
        assertThat(report.getReranker().getScore()).isEqualTo(73);
        assertThat(report.getOverall()).isEqualTo(70);
        assertThat(report.getVerdict()).isEqualTo(Verdict.GOOD);
    }

    @Test
    @DisplayName("an oversized pair is skipped before any request is made")
    void oversizedInputIsSkipped() {
        RerankerService service = service(true, 1_000);

        assertThat(service.score("a".repeat(600), "b".repeat(600))).isEmpty();
        assertThat(calls).hasValue(0);
    }

    @Test
    @DisplayName("a malformed or unsuccessful reply is fail-open")
    void malformedReplyIsIgnored() {
        RerankerService service = service(true, 40_000);
        reply.set("{\"score\":\"not-a-number\",\"verdict\":\"good\"}");

        assertThat(service.score("resume", "job")).isEmpty();

        status.set(500);
        reply.set("{\"error\":\"boom\"}");
        assertThat(service.score("resume", "job")).isEmpty();
    }

    private RerankerService service(boolean enabled, int maxChars) {
        return new RerankerService(enabled, baseUrl, "secret", 1_000, maxChars);
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
