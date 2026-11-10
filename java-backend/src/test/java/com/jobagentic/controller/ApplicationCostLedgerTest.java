package com.jobagentic.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.model.AiCompositionUsage;
import com.jobagentic.model.User;
import com.jobagentic.repository.AiCompositionUsageRepository;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.JWTService;
import com.jobagentic.service.application.AIProvider;
import com.jobagentic.service.application.ComposeResult;
import com.jobagentic.service.application.ComposerCostLedger;
import com.jobagentic.service.application.FakeAIProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The AI composition cost ledger.
 *
 * <p>The properties under test are the ones that make the ledger useful for unit
 * economics without letting it become a second quota: a composed attempt is
 * recorded with its token estimate, a failed attempt is recorded as unknown
 * rather than zero, the summary is account-scoped, and deleting the run does not
 * erase a cost the account already incurred.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
    "app.composer.enabled=true",
    "app.composer.provider=test",
    "app.composer.model=test-model",
    "app.composer.prompt-version=test-prompt",
    "app.composer.composer-version=test",
    "app.composer.cost-per-1k-tokens-micros=10000"
})
@Import(ApplicationCostLedgerTest.ProviderConfig.class)
class ApplicationCostLedgerTest {

    private static final String RESUME = """
        Priya Raman
        priya.raman@email.com  ·  Zürich

        Staff Machine Learning Engineer

        EXPERIENCE
        • Owned search ranking for 42M weekly queries; lifted NDCG@10 by 6.4%.
        """;

    private static final String JOB_URL = "https://example.com/jobs/staff-ml";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AiCompositionUsageRepository usageRepository;

    @Autowired
    private ComposerCostLedger costLedger;

    @Autowired
    private JWTService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @TestConfiguration
    static class ProviderConfig {

        @Bean
        AIProvider aiProvider() {
            return new FakeAIProvider("""
                {"changes":[],"answers":[],"flags":[],"unsupportedRequests":[]}
                """);
        }
    }

    @Test
    void preparingRecordsTheComposerCostAndExposesIt() throws Exception {
        User user = createLocalUser("cost-composed@example.com");
        String bearer = bearer(user);
        saveResume(bearer, RESUME);
        long jobId = saveRole(bearer, JOB_URL, true);

        JsonNode prepared = prepareJson(bearer, jobId, 201);
        int tokens = prepared.get("packet").get("tokenCost").asInt();
        long runId = prepared.get("run").get("id").asLong();

        assertTrue(tokens > 0, "a successful composer call must have a token estimate");
        assertEquals("COMPOSED", prepared.get("packet").get("compositionStatus").asText());

        List<AiCompositionUsage> rows =
            usageRepository.findTop20ByUserIdOrderByCreatedAtDescIdDesc(user.getId());
        assertEquals(1, rows.size());
        AiCompositionUsage row = rows.get(0);
        assertEquals("COMPOSED", row.getStatus());
        assertEquals(runId, row.getRunId());
        assertEquals(tokens, row.getTokenCount());
        assertEquals(tokens * 10L, row.getCostMicros());
        assertEquals("test-model", row.getModel());
        assertEquals("test-prompt", row.getPromptVersion());
        assertEquals("test", row.getComposerVersion());
        assertNull(row.getReason());

        mockMvc.perform(get("/api/applications/costs").header("Authorization", bearer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.allTime.attempts").value(1))
            .andExpect(jsonPath("$.allTime.composed").value(1))
            .andExpect(jsonPath("$.allTime.fallbacks").value(0))
            .andExpect(jsonPath("$.allTime.knownTokens").value(tokens))
            .andExpect(jsonPath("$.allTime.unknownAttempts").value(0))
            .andExpect(jsonPath("$.allTime.estimatedCostMicros").value(tokens * 10))
            .andExpect(jsonPath("$.thisMonth.attempts").value(1))
            .andExpect(jsonPath("$.thisMonth.estimatedCostMicros").value(tokens * 10))
            .andExpect(jsonPath("$.recent", hasSize(1)))
            .andExpect(jsonPath("$.recent[0].runId").value(runId))
            .andExpect(jsonPath("$.recent[0].status").value("COMPOSED"))
            .andExpect(jsonPath("$.recent[0].model").value("test-model"))
            .andExpect(jsonPath("$.recent[0].tokenCount").value(tokens))
            .andExpect(jsonPath("$.recent[0].estimatedCostMicros").value(tokens * 10))
            .andExpect(jsonPath("$.recent[0].reason").value(nullValue()));
    }

    @Test
    void aRefusedDraftKeepsItsKnownTokenCost() throws Exception {
        User user = createLocalUser("cost-refused@example.com");
        String bearer = bearer(user);

        costLedger.record(user.getId(), null, new ComposeResult(
            "original",
            List.of(),
            List.of(),
            List.of("draft_rejected"),
            List.of("The draft invented a certification."),
            "FALLBACK",
            "test-model",
            "test-prompt",
            "test",
            2500));

        mockMvc.perform(get("/api/applications/costs").header("Authorization", bearer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.allTime.attempts").value(1))
            .andExpect(jsonPath("$.allTime.composed").value(0))
            .andExpect(jsonPath("$.allTime.fallbacks").value(1))
            .andExpect(jsonPath("$.allTime.knownTokens").value(2500))
            .andExpect(jsonPath("$.allTime.unknownAttempts").value(0))
            .andExpect(jsonPath("$.allTime.estimatedCostMicros").value(25000))
            .andExpect(jsonPath("$.recent[0].status").value("FALLBACK"))
            .andExpect(jsonPath("$.recent[0].reason", containsString("invented a certification")));
    }

    @Test
    void aFailedCallIsRecordedAsUnknownRatherThanZero() throws Exception {
        User user = createLocalUser("cost-unknown@example.com");
        String bearer = bearer(user);

        costLedger.record(user.getId(), null, new ComposeResult(
            "original",
            List.of(),
            List.of(),
            List.of("model_failed: upstream 500"),
            List.of(),
            "FALLBACK",
            "test-model",
            "test-prompt",
            "test",
            null));

        mockMvc.perform(get("/api/applications/costs").header("Authorization", bearer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.allTime.attempts").value(1))
            .andExpect(jsonPath("$.allTime.fallbacks").value(1))
            .andExpect(jsonPath("$.allTime.knownTokens").value(0))
            .andExpect(jsonPath("$.allTime.unknownAttempts").value(1))
            .andExpect(jsonPath("$.allTime.estimatedCostMicros").value(0))
            .andExpect(jsonPath("$.recent[0].tokenCount").value(nullValue()))
            .andExpect(jsonPath("$.recent[0].estimatedCostMicros").value(nullValue()))
            .andExpect(jsonPath("$.recent[0].reason", containsString("upstream 500")));
    }

    @Test
    void anotherAccountCannotSeeTheLedger() throws Exception {
        User owner = createLocalUser("cost-owner@example.com");
        costLedger.record(owner.getId(), null, new ComposeResult(
            "original",
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            "COMPOSED",
            "test-model",
            "test-prompt",
            "test",
            1000));

        User stranger = createLocalUser("cost-stranger@example.com");
        mockMvc.perform(get("/api/applications/costs").header("Authorization", bearer(stranger)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.allTime.attempts").value(0))
            .andExpect(jsonPath("$.allTime.knownTokens").value(0))
            .andExpect(jsonPath("$.allTime.estimatedCostMicros").value(0))
            .andExpect(jsonPath("$.recent", hasSize(0)));
    }

    @Test
    void deletingTheRunKeepsTheCostRow() throws Exception {
        User user = createLocalUser("cost-cascade@example.com");
        String bearer = bearer(user);
        saveResume(bearer, RESUME);
        long jobId = saveRole(bearer, JOB_URL, true);
        prepareJson(bearer, jobId, 201);

        AiCompositionUsage before =
            usageRepository.findTop20ByUserIdOrderByCreatedAtDescIdDesc(user.getId()).get(0);
        Long rowId = before.getId();
        assertTrue(before.getRunId() != null);

        mockMvc.perform(delete("/api/tracker/" + jobId).header("Authorization", bearer))
            .andExpect(status().isOk());

        AiCompositionUsage after = usageRepository.findById(rowId).orElseThrow();
        assertNull(after.getRunId(), "the cost outlives the run, but the run reference is cleared");
        mockMvc.perform(get("/api/applications/costs").header("Authorization", bearer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.allTime.attempts").value(1))
            .andExpect(jsonPath("$.recent[0].runId").value(nullValue()));
    }

    @Test
    void unauthenticatedCostRequestsAreRefused() throws Exception {
        mockMvc.perform(get("/api/applications/costs"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value("Authentication required"));
    }

    private ResultActions prepare(String bearer, long jobId) throws Exception {
        Map<String, Object> body = Map.of("trackedJobId", jobId);
        return mockMvc.perform(post("/api/applications/prepare")
            .header("Authorization", bearer)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(body)));
    }

    private JsonNode prepareJson(String bearer, long jobId, int expectedStatus) throws Exception {
        String response = prepare(bearer, jobId)
            .andExpect(status().is(expectedStatus))
            .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response);
    }

    private void saveResume(String bearer, String content) throws Exception {
        Map<String, Object> body = Map.of("name", "priya.txt", "content", content);
        mockMvc.perform(post("/api/resumes")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isCreated());
    }

    private long saveRole(String bearer, String jobUrl, boolean withReport) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("jobTitle", "Staff ML Engineer");
        body.put("company", "Northwind");
        body.put("jobUrl", jobUrl);
        body.put("source", "PASTED");
        if (withReport) {
            body.put("report", Map.of(
                "job", Map.of(
                    "title", "Staff ML Engineer",
                    "company", "Northwind",
                    "description", "Own ranking and search relevance for a large corpus."),
                "evidence", List.of(Map.of(
                    "requirement", "Search ranking",
                    "quote", "Owned search ranking for 42M weekly queries; lifted NDCG@10 by 6.4%.",
                    "strength", "strong"))));
        }

        String response = mockMvc.perform(post("/api/tracker")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asLong();
    }

    private User createLocalUser(String email) {
        return userRepository.save(User.builder()
            .email(email)
            .name("Priya Raman")
            .provider("LOCAL")
            .passwordHash(passwordEncoder.encode("password-1234"))
            .emailVerified(true)
            .build());
    }

    private String bearer(User user) {
        return "Bearer " + jwtService.generateToken(user);
    }
}
