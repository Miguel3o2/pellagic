package com.jobagentic.service;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import okhttp3.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * The optional AI editor.
 *
 * <p>It speaks the OpenAI chat-completions shape, which nearly every hosted and
 * local provider now also speaks, so {@code openai.base-url} decides where a
 * request goes. That makes free providers (Groq, OpenRouter, Gemini, Cerebras)
 * and keyless local servers (Ollama, LM Studio) usable without code changes.
 *
 * <p>The deterministic editor lives in {@link ResumeEditorService} and is
 * unrelated: it runs locally and never invents experience. This class is only
 * reached from the opt-in AI endpoints.
 */
@Service
public class AIResumeEditor {

    /** OpenAI's own endpoint. Any other value means a provider was chosen on purpose. */
    static final String DEFAULT_BASE_URL = "https://api.openai.com/v1";

    /**
     * A resume and posting fit comfortably below this; a body that does not is
     * either not a resume or an attempt to make the provider do the parsing.
     * Keeping the cap here as well as on the DTOs covers both documents at once,
     * which per-field limits cannot do.
     */
    static final int MAX_PROMPT_CHARS = 40_000;

    private final OkHttpClient httpClient;
    private final String apiKey;
    private final String baseUrl;
    private final String model;
    private final Gson gson;

    public AIResumeEditor(@Value("${openai.api.key}") String apiKey,
                         @Value("${openai.base-url}") String baseUrl,
                         @Value("${openai.model}") String model) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.baseUrl = normaliseBaseUrl(baseUrl);
        this.model = model;
        this.gson = new Gson();
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build();
    }

    /**
     * True when the editor has somewhere to send a request: a real key for a
     * hosted provider, or a base URL that was pointed at a compatible server.
     * A local server such as Ollama needs no key at all, so choosing one is
     * itself the signal that the editor is wanted.
     */
    public boolean isConfigured() {
        return hasKey() || !DEFAULT_BASE_URL.equals(baseUrl);
    }

    /** The endpoint in use, without credentials — safe to report to the frontend. */
    public String endpoint() {
        return baseUrl;
    }

    public String editResumeWithMissingSkills(String originalResume, List<String> missingSkills, String jobDescription) {
        String prompt = buildEditPrompt(originalResume, missingSkills, jobDescription);
        // Editing is a transformation of text the applicant supplied, not a
        // creative task. Sampling here only makes the same request produce a
        // different draft, so this path asks for the least random answer.
        return complete(prompt, 0.0);
    }

    public String suggestResumeImprovements(String resume, String jobDescription) {
        String prompt = buildSuggestionPrompt(resume, jobDescription);
        return complete(prompt, 0.7);
    }

    private boolean hasKey() {
        return !apiKey.isBlank() && !apiKey.startsWith("your-openai");
    }

    private static String normaliseBaseUrl(String value) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty()) {
            return DEFAULT_BASE_URL;
        }
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private String complete(String userPrompt, double temperature) {
        if (!isConfigured()) {
            throw new IllegalStateException(
                "The AI editor is switched off. Set OPENAI_API_KEY for a hosted provider, or point "
                    + "OPENAI_BASE_URL at any OpenAI-compatible server (a local one needs no key). "
                    + "Use the automatic editor instead — it runs locally and never invents experience.");
        }
        if (userPrompt.length() > MAX_PROMPT_CHARS) {
            throw new IllegalArgumentException(
                "This request is too large for the AI editor (limit "
                    + MAX_PROMPT_CHARS + " characters across the resume and job description). "
                    + "Shorten either document and try again.");
        }
        try {
            JsonObject requestBody = new JsonObject();
            requestBody.addProperty("model", model);
            requestBody.addProperty("temperature", temperature);
            requestBody.addProperty("max_tokens", 2000);

            JsonObject systemMessage = new JsonObject();
            systemMessage.addProperty("role", "system");
            systemMessage.addProperty("content",
                "You are a resume editor that may only ADD. You never rewrite. " +
                "You return the resume you were given, character for character, with any words you " +
                "contribute wrapped in square brackets and nothing else altered. " +
                "An unmarked change is a claim the applicant never made, which is the one thing you " +
                "must never produce. Reply with plain text only: no markdown, no headings marked with " +
                "#, no bold, no code fences, no commentary.");

            JsonObject userMessage = new JsonObject();
            userMessage.addProperty("role", "user");
            userMessage.addProperty("content", userPrompt);

            requestBody.add("messages", gson.toJsonTree(new Object[]{systemMessage, userMessage}));

            Request.Builder builder = new Request.Builder()
                .url(baseUrl + "/chat/completions")
                .addHeader("Content-Type", "application/json")
                .post(RequestBody.create(requestBody.toString(), MediaType.parse("application/json")));

            // Local servers take no credentials; sending an empty bearer token
            // makes some of them reject the request, so only send it when set.
            if (hasKey()) {
                builder.addHeader("Authorization", "Bearer " + apiKey);
            }

            Request request = builder.build();

            try (Response response = httpClient.newCall(request).execute()) {
                String responseBody = response.body() == null ? "" : response.body().string();

                if (!response.isSuccessful()) {
                    throw new IOException("HTTP " + response.code() + " from " + baseUrl
                        + " — " + summarise(responseBody));
                }
                return extractContent(responseBody);
            }
        } catch (IOException e) {
            throw new RuntimeException("AI provider call failed: " + e.getMessage(), e);
        }
    }

    /** Reads the completion out of a chat-completions reply, explaining any surprise. */
    private String extractContent(String responseBody) throws IOException {
        JsonObject json = gson.fromJson(responseBody, JsonObject.class);
        if (json == null) {
            throw new IOException("Unreadable response from " + baseUrl + " — " + summarise(responseBody));
        }
        if (json.has("error")) {
            throw new IOException("Provider error — " + summarise(responseBody));
        }
        JsonElement choices = json.get("choices");
        if (choices == null || !choices.isJsonArray() || choices.getAsJsonArray().isEmpty()) {
            throw new IOException("No choices in response — " + summarise(responseBody));
        }
        JsonElement message = choices.getAsJsonArray().get(0).getAsJsonObject().get("message");
        if (message == null || !message.isJsonObject()) {
            throw new IOException("No message in response — " + summarise(responseBody));
        }
        JsonElement content = message.getAsJsonObject().get("content");
        if (content == null || content.isJsonNull()) {
            throw new IOException("Empty completion — " + summarise(responseBody));
        }
        return content.getAsString();
    }

    /** One line of a provider's answer, short enough to put in an error message. */
    private static String summarise(String body) {
        String flat = body == null ? "" : body.replaceAll("\\s+", " ").trim();
        return flat.length() > 300 ? flat.substring(0, 300) + "..." : flat;
    }

    private String buildEditPrompt(String resume, List<String> missingSkills, String jobDescription) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("Rewrite nothing. Add the candidate skills below to the resume, where — and only where — the ")
            .append("resume already shows the work that would use them.\n\n");
        List<String> gaps = missingSkills == null ? List.of() : missingSkills;
        prompt.append("CANDIDATE SKILLS: ").append(String.join(", ", gaps)).append("\n\n");
        prompt.append("JOB DESCRIPTION: ").append(jobDescription).append("\n\n");
        prompt.append("ORIGINAL RESUME:\n").append(resume).append("\n\n");
        prompt.append("RULES:\n");
        prompt.append("1. Reproduce the ORIGINAL RESUME exactly: same lines, same order, same punctuation, same ")
            .append("casing, same bullet markers.\n");
        prompt.append("2. Change nothing outside square brackets. Do not reword, reorder, merge, split, add or ")
            .append("delete a single unmarked word.\n");
        prompt.append("3. Where a skill fits work the resume already describes, wrap it in square brackets, for ")
            .append("example: - Packaged the service as a Docker image [and deployed it to Kubernetes] on the ")
            .append("platform team's servers.\n");
        prompt.append("4. Bracket the whole phrase you add, not just the skill name. Never leave an added word ")
            .append("outside brackets.\n");
        prompt.append("5. If a skill cannot be attached to work the resume already shows, leave it out. Unsupported ")
            .append("skills are already reported to the applicant as gaps; it is not your job to fit them all in.\n");
        prompt.append("6. Plain text only. No markdown, no # headings, no bold, no italics, no horizontal rules, ")
            .append("no code fences.\n");
        prompt.append("7. Reply with the resume and nothing else — no greeting, no explanation, no notes.\n");

        return prompt.toString();
    }

    private String buildSuggestionPrompt(String resume, String jobDescription) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("Please review this resume against the job description and provide specific improvement suggestions:\n\n");
        prompt.append("JOB DESCRIPTION:\n").append(jobDescription).append("\n\n");
        prompt.append("RESUME:\n").append(resume).append("\n\n");
        prompt.append("Provide 3-5 specific, actionable suggestions to improve this resume for this job. ");
        prompt.append("Focus on: 1) Missing keywords/skills, 2) Formatting improvements, 3) Content enhancements.");

        return prompt.toString();
    }
}
