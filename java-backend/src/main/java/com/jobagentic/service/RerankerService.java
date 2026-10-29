package com.jobagentic.service;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.jobagentic.model.EvaluationReport;
import com.jobagentic.model.JobPosting;
import com.jobagentic.model.RerankerSignal;
import com.jobagentic.model.Verdict;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Optional client for the local cross-encoder sidecar.
 *
 * <p>The deterministic scorer in {@link EvaluationService} remains the product
 * score and guard. This service only adds a second opinion when
 * {@code RERANKER_ENABLED=true}; every failure — disabled, unavailable, slow,
 * oversized, malformed — is fail-open and leaves the deterministic report
 * exactly as it was.
 *
 * <p>Request bodies are passed to the sidecar and are not logged here. The
 * sidecar is expected to run on loopback or a private network, and it does not
 * persist or train on requests.
 */
@Service
public class RerankerService {

    private static final Logger logger = LoggerFactory.getLogger(RerankerService.class);
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    private static final String NOTE =
        "Advisory only. The deterministic score remains the guard; this model was trained on synthetic data.";

    private final boolean enabled;
    private final String baseUrl;
    private final String token;
    private final int timeoutMs;
    private final int maxChars;
    private final OkHttpClient httpClient;
    private final Gson gson = new Gson();

    public RerankerService(
            @Value("${app.reranker.enabled:false}") boolean enabled,
            @Value("${app.reranker.url:http://127.0.0.1:8090}") String baseUrl,
            @Value("${app.reranker.token:}") String token,
            @Value("${app.reranker.timeout-ms:3000}") int timeoutMs,
            @Value("${app.reranker.max-chars:40000}") int maxChars) {
        this.enabled = enabled;
        this.baseUrl = normalizeBaseUrl(baseUrl);
        this.token = token == null ? "" : token.trim();
        this.timeoutMs = Math.max(250, timeoutMs);
        this.maxChars = Math.max(1_000, maxChars);
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(this.timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(this.timeoutMs, TimeUnit.MILLISECONDS)
            .writeTimeout(this.timeoutMs, TimeUnit.MILLISECONDS)
            .build();
    }

    /** True when the operator turned the sidecar on and gave it an address. */
    public boolean isConfigured() {
        return enabled && !baseUrl.isBlank();
    }

    /**
     * Attach a model signal to a deterministic report, if the sidecar answers.
     * This method never throws and never changes the report's score or verdict.
     */
    public void enrich(EvaluationReport report, String resumeText, JobPosting job) {
        if (report == null || !isConfigured() || job == null) {
            return;
        }
        score(resumeText, jobText(job)).ifPresent(report::setReranker);
    }

    /**
     * Ask the sidecar for a score. Returns empty on any failure so callers can
     * keep the deterministic result without special-casing.
     */
    public Optional<RerankerSignal> score(String resumeText, String jobText) {
        if (!isConfigured() || resumeText == null || resumeText.isBlank()
                || jobText == null || jobText.isBlank()) {
            return Optional.empty();
        }
        if ((long) resumeText.length() + jobText.length() > maxChars) {
            logger.debug("Skipping reranker: input exceeds {} characters", maxChars);
            return Optional.empty();
        }

        JsonObject payload = new JsonObject();
        payload.addProperty("resume", resumeText);
        payload.addProperty("job_text", jobText);

        Request.Builder builder = new Request.Builder()
            .url(baseUrl + "/score")
            .post(RequestBody.create(payload.toString(), JSON))
            .header("Accept", "application/json");
        if (!token.isBlank()) {
            builder.header("Authorization", "Bearer " + token);
        }

        try (Response response = httpClient.newCall(builder.build()).execute()) {
            if (!response.isSuccessful()) {
                logger.warn("Reranker returned HTTP {}", response.code());
                return Optional.empty();
            }
            String body = response.body() == null ? "" : response.body().string();
            return parse(body);
        } catch (IOException e) {
            // A missing sidecar is an expected state, not a report failure.
            logger.debug("Reranker unavailable: {}", e.toString());
            return Optional.empty();
        } catch (RuntimeException e) {
            logger.warn("Reranker response could not be read: {}", e.toString());
            return Optional.empty();
        }
    }

    private Optional<RerankerSignal> parse(String body) {
        try {
            JsonObject json = gson.fromJson(body, JsonObject.class);
            if (json == null) {
                return Optional.empty();
            }
            JsonElement scoreElement = json.get("score");
            JsonElement verdictElement = json.get("verdict");
            if (scoreElement == null || verdictElement == null) {
                return Optional.empty();
            }
            double rawScore = scoreElement.getAsDouble();
            if (!Double.isFinite(rawScore) || rawScore < 0 || rawScore > 100) {
                return Optional.empty();
            }
            Verdict verdict = parseVerdict(verdictElement.getAsString());
            if (verdict == null) {
                return Optional.empty();
            }
            String model = json.has("model") && !json.get("model").isJsonNull()
                ? json.get("model").getAsString()
                : "pelagic-reranker";
            if (model.isBlank()) {
                model = "pelagic-reranker";
            }
            if (model.length() > 120) {
                model = model.substring(0, 120);
            }
            return Optional.of(RerankerSignal.builder()
                .score((int) Math.round(rawScore))
                .verdict(verdict)
                .model(model)
                .note(NOTE)
                .build());
        } catch (RuntimeException e) {
            logger.warn("Reranker returned a malformed response: {}", e.toString());
            return Optional.empty();
        }
    }

    private static Verdict parseVerdict(String value) {
        if (value == null) {
            return null;
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "strong" -> Verdict.STRONG;
            case "good" -> Verdict.GOOD;
            case "fair" -> Verdict.FAIR;
            case "weak" -> Verdict.WEAK;
            default -> null;
        };
    }

    /**
     * The same posting text shape the synthetic dataset used, so the online
     * signal sees what the checkpoint was trained to read.
     */
    static String jobText(JobPosting job) {
        return safe(job.getTitle()) + "\n"
            + safe(job.getCompany()) + " - " + safe(job.getLocation()) + "\n"
            + safe(job.getSeniority()) + " | " + safe(job.getDomain()) + "\n\n"
            + safe(job.getDescription());
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static String normalizeBaseUrl(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().replaceAll("/+$", "");
    }
}
