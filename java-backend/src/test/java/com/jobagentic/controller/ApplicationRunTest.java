package com.jobagentic.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.model.User;
import com.jobagentic.repository.ApplicationRunRepository;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.JWTService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The application state machine.
 *
 * <p>The properties under test are the ones that protect the customer from us:
 * the packet cannot drift from what was approved, nothing can be reported
 * submitted without a confirmation, a role cannot be applied to twice, and the
 * tracker's applied date moves with the submission rather than with an edit.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApplicationRunTest {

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
    private ApplicationRunRepository applicationRunRepository;

    @Autowired
    private JWTService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void preparingRequiresAResumeOnTheAccount() throws Exception {
        User user = createLocalUser("app-no-resume@example.com");
        String bearer = bearer(user);
        long jobId = saveRole(bearer, JOB_URL, true);

        prepare(bearer, jobId)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("Save a resume to your account")));
    }

    @Test
    void preparingRequiresAScoredRole() throws Exception {
        User user = createLocalUser("app-unscored@example.com");
        String bearer = bearer(user);
        saveResume(bearer, RESUME);
        long jobId = saveRole(bearer, JOB_URL, false);

        prepare(bearer, jobId)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("Score this role")));
    }

    @Test
    void preparingRequiresAPostingLink() throws Exception {
        User user = createLocalUser("app-no-link@example.com");
        String bearer = bearer(user);
        saveResume(bearer, RESUME);
        long jobId = saveRole(bearer, null, true);

        prepare(bearer, jobId)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("no link to apply on")));
    }

    @Test
    void thePacketIsFrozenWithTheResumeAndTheLetter() throws Exception {
        User user = createLocalUser("app-freeze@example.com");
        String bearer = bearer(user);
        saveResume(bearer, RESUME);
        long jobId = saveRole(bearer, JOB_URL, true);

        JsonNode prepared = prepareJson(bearer, jobId, 201);
        JsonNode run = prepared.get("run");
        JsonNode packet = prepared.get("packet");

        assertEquals("PREPARED", run.get("state").asText());
        assertEquals(0, packet.get("answers").size());
        assertEquals(RESUME, packet.get("resumeContent").asText());
        assertEquals(JOB_URL, packet.get("jobUrl").asText());
        assertEquals("Staff ML Engineer", packet.get("jobTitle").asText());
        assertTrue(packet.get("coverLetter").asText().contains("42M"));
        assertEquals(64, run.get("packetHash").asText().length());

        String resumes = mockMvc.perform(get("/api/resumes").header("Authorization", bearer))
            .andReturn().getResponse().getContentAsString();
        String resumeHash = objectMapper.readTree(resumes).get(0).get("contentHash").asText();
        assertEquals(resumeHash, packet.get("resumeHash").asText());
    }

    @Test
    void preparingTwiceReturnsTheOpenRunInsteadOfADuplicate() throws Exception {
        User user = createLocalUser("app-idempotent@example.com");
        String bearer = bearer(user);
        saveResume(bearer, RESUME);
        long jobId = saveRole(bearer, JOB_URL, true);

        long first = prepareJson(bearer, jobId, 201).get("run").get("id").asLong();
        long second = prepareJson(bearer, jobId, 200).get("run").get("id").asLong();

        assertEquals(first, second);
        mockMvc.perform(get("/api/applications").header("Authorization", bearer))
            .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void confirmingRequiresThePacketThatWasPrepared() throws Exception {
        User user = createLocalUser("app-confirm@example.com");
        String bearer = bearer(user);
        saveResume(bearer, RESUME);
        long jobId = saveRole(bearer, JOB_URL, true);

        JsonNode prepared = prepareJson(bearer, jobId, 201);
        long id = prepared.get("run").get("id").asLong();
        String hash = prepared.get("run").get("packetHash").asText();

        confirm(bearer, id, "0".repeat(64))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message", containsString("not the packet that was prepared")));

        confirm(bearer, id, hash)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.run.state").value("CONFIRMED"))
            .andExpect(jsonPath("$.run.confirmedAt", notNullValue()));
    }

    @Test
    void nothingCanBeReportedSubmittedBeforeItIsConfirmed() throws Exception {
        User user = createLocalUser("app-submit-early@example.com");
        String bearer = bearer(user);
        saveResume(bearer, RESUME);
        long jobId = saveRole(bearer, JOB_URL, true);
        long id = prepareJson(bearer, jobId, 201).get("run").get("id").asLong();

        mockMvc.perform(post("/api/applications/" + id + "/submitted").header("Authorization", bearer))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("Only a confirmed application")));
    }

    @Test
    void reportingSubmissionStampsTheRoleApplied() throws Exception {
        User user = createLocalUser("app-submit@example.com");
        String bearer = bearer(user);
        saveResume(bearer, RESUME);
        long jobId = saveRole(bearer, JOB_URL, true);
        long id = preparedAndConfirmed(bearer, jobId);

        mockMvc.perform(post("/api/applications/" + id + "/submitted").header("Authorization", bearer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("SUBMITTED"))
            .andExpect(jsonPath("$.submittedAt", notNullValue()));

        mockMvc.perform(get("/api/tracker/" + jobId).header("Authorization", bearer))
            .andExpect(jsonPath("$.job.status").value("APPLIED"))
            .andExpect(jsonPath("$.job.appliedAt", notNullValue()));

        mockMvc.perform(get("/api/tracker/" + jobId + "/events").header("Authorization", bearer))
            .andExpect(jsonPath("$", hasSize(2)))
            .andExpect(jsonPath("$[1].toStatus").value("APPLIED"));
    }

    @Test
    void aLateSubmissionDoesNotDragAnInterviewBackToApplied() throws Exception {
        User user = createLocalUser("app-interviewing@example.com");
        String bearer = bearer(user);
        saveResume(bearer, RESUME);
        long jobId = saveRole(bearer, JOB_URL, true);

        Map<String, Object> move = new LinkedHashMap<>();
        move.put("status", "INTERVIEWING");
        mockMvc.perform(patch("/api/tracker/" + jobId)
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(move)))
            .andExpect(status().isOk());

        long id = preparedAndConfirmed(bearer, jobId);
        mockMvc.perform(post("/api/applications/" + id + "/submitted").header("Authorization", bearer))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/tracker/" + jobId).header("Authorization", bearer))
            .andExpect(jsonPath("$.job.status").value("INTERVIEWING"))
            .andExpect(jsonPath("$.job.appliedAt", notNullValue()));
    }

    @Test
    void aSecondApplicationToTheSameRoleIsRefused() throws Exception {
        User user = createLocalUser("app-duplicate@example.com");
        String bearer = bearer(user);
        saveResume(bearer, RESUME);
        long jobId = saveRole(bearer, JOB_URL, true);
        long id = preparedAndConfirmed(bearer, jobId);

        mockMvc.perform(post("/api/applications/" + id + "/submitted").header("Authorization", bearer))
            .andExpect(status().isOk());

        prepare(bearer, jobId)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("already applied")));
    }

    @Test
    void cancellingLetsTheCustomerStartAFreshAttempt() throws Exception {
        User user = createLocalUser("app-cancel@example.com");
        String bearer = bearer(user);
        saveResume(bearer, RESUME);
        long jobId = saveRole(bearer, JOB_URL, true);

        long first = prepareJson(bearer, jobId, 201).get("run").get("id").asLong();

        mockMvc.perform(post("/api/applications/" + first + "/cancel").header("Authorization", bearer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("CANCELLED"));

        JsonNode second = prepareJson(bearer, jobId, 201);
        long secondId = second.get("run").get("id").asLong();

        assertNotEquals(first, secondId);
        assertEquals(1, second.get("run").get("attempt").asInt());
    }

    @Test
    void aFailedSubmissionRecordsWhyAndCanBeRetried() throws Exception {
        User user = createLocalUser("app-failed@example.com");
        String bearer = bearer(user);
        saveResume(bearer, RESUME);
        long jobId = saveRole(bearer, JOB_URL, true);
        long id = preparedAndConfirmed(bearer, jobId);

        Map<String, Object> body = Map.of("reason", "The form rejected the attached file.");
        mockMvc.perform(post("/api/applications/" + id + "/failed")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("FAILED"))
            .andExpect(jsonPath("$.failureReason").value("The form rejected the attached file."));

        prepareJson(bearer, jobId, 201);
    }

    @Test
    void anotherAccountCanNeitherSeeNorActOnIt() throws Exception {
        User owner = createLocalUser("app-owner@example.com");
        String ownerBearer = bearer(owner);
        saveResume(ownerBearer, RESUME);
        long jobId = saveRole(ownerBearer, JOB_URL, true);
        JsonNode prepared = prepareJson(ownerBearer, jobId, 201);
        long id = prepared.get("run").get("id").asLong();
        String hash = prepared.get("run").get("packetHash").asText();

        User stranger = createLocalUser("app-stranger@example.com");
        String strangerBearer = bearer(stranger);

        mockMvc.perform(get("/api/applications").header("Authorization", strangerBearer))
            .andExpect(jsonPath("$", hasSize(0)));
        mockMvc.perform(get("/api/applications/" + id).header("Authorization", strangerBearer))
            .andExpect(status().isNotFound());
        confirm(strangerBearer, id, hash).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/applications/" + id + "/cancel").header("Authorization", strangerBearer))
            .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/applications/" + id + "/submitted").header("Authorization", strangerBearer))
            .andExpect(status().isNotFound());

        // The refused attempts must have left the owner's run exactly where it was.
        mockMvc.perform(get("/api/applications/" + id).header("Authorization", ownerBearer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.run.state").value("PREPARED"));
    }

    @Test
    void unauthenticatedRequestsAreRefusedByTheSecurityChain() throws Exception {
        mockMvc.perform(get("/api/applications"))
            .andExpect(status().isUnauthorized())
            // The chain's message, proving the route is in SECURED_ENDPOINTS.
            .andExpect(jsonPath("$.message").value("Authentication required"));
    }

    @Test
    void theTimelineRecordsEachMoveInOrder() throws Exception {
        User user = createLocalUser("app-timeline@example.com");
        String bearer = bearer(user);
        saveResume(bearer, RESUME);
        long jobId = saveRole(bearer, JOB_URL, true);
        long id = preparedAndConfirmed(bearer, jobId);

        mockMvc.perform(post("/api/applications/" + id + "/submitted").header("Authorization", bearer))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/applications/" + id + "/events").header("Authorization", bearer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(3)))
            .andExpect(jsonPath("$[0].kind").value("PREPARED"))
            .andExpect(jsonPath("$[0].toState").value("PREPARED"))
            .andExpect(jsonPath("$[1].kind").value("CONFIRMED"))
            .andExpect(jsonPath("$[1].fromState").value("PREPARED"))
            .andExpect(jsonPath("$[1].toState").value("CONFIRMED"))
            .andExpect(jsonPath("$[2].kind").value("SUBMITTED"))
            .andExpect(jsonPath("$[2].fromState").value("CONFIRMED"))
            .andExpect(jsonPath("$[2].toState").value("SUBMITTED"));
    }

    @Test
    void deletingTheTrackedRoleRemovesItsRuns() throws Exception {
        User user = createLocalUser("app-cascade@example.com");
        String bearer = bearer(user);
        saveResume(bearer, RESUME);
        long jobId = saveRole(bearer, JOB_URL, true);
        long id = prepareJson(bearer, jobId, 201).get("run").get("id").asLong();

        mockMvc.perform(delete("/api/tracker/" + jobId).header("Authorization", bearer))
            .andExpect(status().isOk());

        assertTrue(applicationRunRepository.findById(id).isEmpty());
        mockMvc.perform(get("/api/applications/" + id).header("Authorization", bearer))
            .andExpect(status().isNotFound());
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

    private ResultActions confirm(String bearer, long id, String packetHash) throws Exception {
        Map<String, Object> body = Map.of("packetHash", packetHash);
        return mockMvc.perform(post("/api/applications/" + id + "/confirm")
            .header("Authorization", bearer)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(body)));
    }

    private long preparedAndConfirmed(String bearer, long jobId) throws Exception {
        JsonNode prepared = prepareJson(bearer, jobId, 201);
        long id = prepared.get("run").get("id").asLong();
        String hash = prepared.get("run").get("packetHash").asText();

        confirm(bearer, id, hash).andExpect(status().isOk());
        return id;
    }

    private long saveResume(String bearer, String content) throws Exception {
        Map<String, Object> body = Map.of("name", "priya.txt", "content", content);
        String response = mockMvc.perform(post("/api/resumes")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asLong();
    }

    private long saveRole(String bearer, String jobUrl, boolean withReport) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("jobTitle", "Staff ML Engineer");
        body.put("company", "Northwind");
        if (jobUrl != null) {
            body.put("jobUrl", jobUrl);
        }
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
