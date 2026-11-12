package com.jobagentic.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.model.ApplicationAnswer;
import com.jobagentic.model.ApplicationPacket;
import com.jobagentic.model.ApplicationRun;
import com.jobagentic.model.ApplicationTask;
import com.jobagentic.model.Subscription;
import com.jobagentic.model.SubscriptionPlan;
import com.jobagentic.model.SubscriptionStatus;
import com.jobagentic.model.User;
import com.jobagentic.repository.ApplicationRunRepository;
import com.jobagentic.repository.ApplicationTaskRepository;
import com.jobagentic.repository.ApplicationUsageRepository;
import com.jobagentic.repository.SubscriptionRepository;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.AutomationService;
import com.jobagentic.service.JWTService;
import com.jobagentic.util.Hashes;
import com.jobagentic.util.Timestamps;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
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
 * The automation engine: who may spend, how much, what waits, and what is
 * counted.
 *
 * <p>Every test starts from an empty automation state, because a sweep is a
 * global pass and a subscription left behind by a previous test would be swept
 * with it. The scheduler is off under the test profile; each test calls
 * {@code sweep()} explicitly.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AutomationTest {

    private static final String RESUME = """
        Priya Raman
        priya.raman@email.com  ·  Zürich

        Staff Machine Learning Engineer

        EXPERIENCE
        • Owned search ranking for 42M weekly queries; lifted NDCG@10 by 6.4%.
        """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private SubscriptionRepository subscriptionRepository;

    @Autowired
    private ApplicationTaskRepository taskRepository;

    @Autowired
    private ApplicationUsageRepository usageRepository;

    @Autowired
    private ApplicationRunRepository applicationRunRepository;

    @Autowired
    private AutomationService automationService;

    @Autowired
    private JWTService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void clearAutomationState() {
        // Order matters: tasks point at runs, runs cascade their events, and the
        // usage ledger deliberately points at neither.
        usageRepository.deleteAll();
        taskRepository.deleteAll();
        applicationRunRepository.deleteAll();
        subscriptionRepository.deleteAll();
    }

    @Test
    void anAuthorisedPlanQueuesWorkAndReservesItsQuota() throws Exception {
        User user = createLocalUser("auto-plan@example.com");
        String bearer = bearer(user);
        saveResume(bearer);
        saveRole(bearer, "Staff ML Engineer", "Northwind", 88, "auto-a");
        saveRole(bearer, "Senior ML Engineer", "Contoso", 81, "auto-b");
        subscribe(user, SubscriptionPlan.STARTER, true);

        assertEquals(2, automationService.sweep());

        mockMvc.perform(get("/api/automation/tasks").header("Authorization", bearer))
            .andExpect(jsonPath("$", hasSize(2)))
            .andExpect(jsonPath("$[0].state").value("QUEUED"))
            .andExpect(jsonPath("$[0].runId").isNumber());

        mockMvc.perform(get("/api/subscription").header("Authorization", bearer))
            .andExpect(jsonPath("$.plan").value("STARTER"))
            .andExpect(jsonPath("$.used").value(0))
            .andExpect(jsonPath("$.inFlight").value(2))
            .andExpect(jsonPath("$.remaining").value(198));

        mockMvc.perform(get("/api/applications").header("Authorization", bearer))
            .andExpect(jsonPath("$", hasSize(2)))
            .andExpect(jsonPath("$[0].state").value("CONFIRMED"));
    }

    @Test
    void aPlanWithoutTheStandingInstructionDoesNothing() throws Exception {
        User user = createLocalUser("auto-off@example.com");
        String bearer = bearer(user);
        saveResume(bearer);
        saveRole(bearer, "Staff ML Engineer", "Northwind", 88, "auto-off");
        subscribe(user, SubscriptionPlan.STARTER, false);

        assertEquals(0, automationService.sweep());
    }

    @Test
    void theFreePlanHasNoAllowance() throws Exception {
        User user = createLocalUser("auto-free@example.com");
        String bearer = bearer(user);
        saveResume(bearer);
        saveRole(bearer, "Staff ML Engineer", "Northwind", 88, "auto-free");
        subscribe(user, SubscriptionPlan.FREE, true);

        assertEquals(0, automationService.sweep());
    }

    @Test
    void rolesBelowTheFitThresholdAreLeftAlone() throws Exception {
        User user = createLocalUser("auto-fit@example.com");
        String bearer = bearer(user);
        saveResume(bearer);
        saveRole(bearer, "Staff ML Engineer", "Northwind", 91, "auto-fit-good");
        saveRole(bearer, "Data Analyst", "Contoso", 55, "auto-fit-bad");
        subscribe(user, SubscriptionPlan.STARTER, true);

        assertEquals(1, automationService.sweep());

        mockMvc.perform(get("/api/automation/tasks").header("Authorization", bearer))
            .andExpect(jsonPath("$", hasSize(1)));
        mockMvc.perform(get("/api/applications").header("Authorization", bearer))
            .andExpect(jsonPath("$[0].jobTitle").value("Staff ML Engineer"));
    }

    @Test
    void theReviewGateHoldsAPacketUntilItIsApproved() throws Exception {
        User user = createLocalUser("auto-review@example.com");
        String bearer = bearer(user);
        saveResume(bearer);
        saveRole(bearer, "Staff ML Engineer", "Northwind", 88, "auto-review");
        subscribe(user, SubscriptionPlan.STARTER, true, true);

        assertEquals(1, automationService.sweep());

        mockMvc.perform(get("/api/subscription").header("Authorization", bearer))
            .andExpect(jsonPath("$.approvalRequired").value(true))
            .andExpect(jsonPath("$.inFlight").value(1))
            .andExpect(jsonPath("$.remaining").value(199));

        String taskResponse = mockMvc.perform(get("/api/automation/tasks")
                .header("Authorization", bearer))
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].state").value("PENDING_APPROVAL"))
            .andExpect(jsonPath("$[0].jobTitle").value("Staff ML Engineer"))
            .andExpect(jsonPath("$[0].company").value("Northwind"))
            .andReturn().getResponse().getContentAsString();
        long taskId = objectMapper.readTree(taskResponse).get(0).get("id").asLong();

        // The browser cannot take work that is still waiting for a person.
        mockMvc.perform(post("/api/automation/tasks/claim").header("Authorization", bearer))
            .andExpect(status().isNoContent());

        // Reading the packet does not claim it or move its state.
        mockMvc.perform(get("/api/automation/tasks/" + taskId).header("Authorization", bearer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.task.state").value("PENDING_APPROVAL"))
            .andExpect(jsonPath("$.application.packet.jobTitle").value("Staff ML Engineer"));

        mockMvc.perform(post("/api/automation/tasks/" + taskId + "/approve")
                .header("Authorization", bearer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("QUEUED"));

        JsonNode claimed = claim(bearer);
        assertEquals("CLAIMED", claimed.get("task").get("state").asText());
        assertEquals(taskId, claimed.get("task").get("id").asLong());
    }

    @Test
    void aSensitiveOrLegalAnswerMustBeConfirmedBeforeThePacketCanBeReleased() throws Exception {
        User user = createLocalUser("auto-confirm@example.com");
        String bearer = bearer(user);
        saveResume(bearer);
        saveRole(bearer, "Staff ML Engineer", "Northwind", 88, "auto-confirm");
        subscribe(user, SubscriptionPlan.STARTER, true, true);
        automationService.sweep();

        String taskResponse = mockMvc.perform(get("/api/automation/tasks")
                .header("Authorization", bearer))
            .andExpect(jsonPath("$", hasSize(1)))
            .andReturn().getResponse().getContentAsString();
        JsonNode task = objectMapper.readTree(taskResponse).get(0);
        long taskId = task.get("id").asLong();

        // Put an unconfirmed legal attestation into the frozen packet, the way the
        // composer does when it drafts every question but leaves legal text blank.
        ApplicationRun run = applicationRunRepository.findById(task.get("runId").asLong()).orElseThrow();
        ApplicationPacket packet = objectMapper.readValue(run.getPacketJson(), ApplicationPacket.class);
        ApplicationAnswer legal = new ApplicationAnswer(
            "I certify that the information provided in this application is true and complete.",
            "",
            "MODEL",
            List.of(),
            0.0,
            "LEGAL_ATTESTATION",
            false,
            List.of("requires_confirmation", "legal_attestation_requires_user_action", "requires_user_input"),
            true);
        String json = objectMapper.writeValueAsString(packet.withAnswers(List.of(legal)));
        String oldHash = run.getPacketHash();
        run.setPacketJson(json);
        run.setPacketHash(Hashes.sha256(json));
        applicationRunRepository.save(run);

        // An empty approval cannot release a packet with an unconfirmed legal item.
        mockMvc.perform(post("/api/automation/tasks/" + taskId + "/approve")
                .header("Authorization", bearer))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("Confirm each sensitive or legal answer")));
        assertEquals("PENDING_APPROVAL", stateOf(taskId));

        // Confirming the item re-freezes the packet and releases the task.
        mockMvc.perform(post("/api/automation/tasks/" + taskId + "/approve")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"confirmedAnswers\":[0]}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("QUEUED"));

        JsonNode detail = objectMapper.readTree(mockMvc.perform(get("/api/automation/tasks/" + taskId)
                .header("Authorization", bearer))
            .andReturn().getResponse().getContentAsString());
        assertTrue(detail.get("application").get("packet").get("answers").get(0)
            .get("explicitlyConfirmed").asBoolean());
        assertNotEquals(oldHash, detail.get("application").get("run").get("packetHash").asText());
    }

    @Test
    void skippingAPendingPacketCancelsTheRunAndReturnsTheReservation() throws Exception {
        User user = createLocalUser("auto-review-skip@example.com");
        String bearer = bearer(user);
        saveResume(bearer);
        saveRole(bearer, "Staff ML Engineer", "Northwind", 88, "auto-review-skip");
        subscribe(user, SubscriptionPlan.STARTER, true, true);
        automationService.sweep();

        String taskResponse = mockMvc.perform(get("/api/automation/tasks")
                .header("Authorization", bearer))
            .andReturn().getResponse().getContentAsString();
        long taskId = objectMapper.readTree(taskResponse).get(0).get("id").asLong();
        long runId = objectMapper.readTree(taskResponse).get(0).get("runId").asLong();

        mockMvc.perform(post("/api/automation/tasks/" + taskId + "/skip")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"The letter overstates my search work.\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("SKIPPED"))
            .andExpect(jsonPath("$.lastError").value("The letter overstates my search work."));

        mockMvc.perform(get("/api/applications/" + runId).header("Authorization", bearer))
            .andExpect(jsonPath("$.run.state").value("FAILED"));
        mockMvc.perform(get("/api/subscription").header("Authorization", bearer))
            .andExpect(jsonPath("$.inFlight").value(0))
            .andExpect(jsonPath("$.remaining").value(200));
        assertEquals(0, usageRepository.count());
    }

    @Test
    void aNewAccountStartsBehindTheReviewGate() throws Exception {
        User user = createLocalUser("auto-default-review@example.com");

        mockMvc.perform(get("/api/subscription").header("Authorization", bearer(user)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.approvalRequired").value(true))
            .andExpect(jsonPath("$.unattendedAllowed").value(false));
    }

    @Test
    void theReviewGateCannotBeTurnedOffDuringLaunch() throws Exception {
        User user = createLocalUser("auto-locked-review@example.com");
        String bearer = bearer(user);
        subscribe(user, SubscriptionPlan.STARTER, true, true);

        mockMvc.perform(patch("/api/subscription/automation")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"requireApproval\":false}"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("Conflict"))
            .andExpect(jsonPath("$.message").value(containsString("Review is required during launch")));

        mockMvc.perform(get("/api/subscription").header("Authorization", bearer))
            .andExpect(jsonPath("$.approvalRequired").value(true));
    }

    @Test
    void theReviewGateCanBeTurnedOnWithoutChangingTheStandingInstruction() throws Exception {
        User user = createLocalUser("auto-review-toggle@example.com");
        String bearer = bearer(user);
        subscribe(user, SubscriptionPlan.STARTER, true);

        mockMvc.perform(patch("/api/subscription/automation")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"requireApproval\":true}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.automationEnabled").value(true))
            .andExpect(jsonPath("$.approvalRequired").value(true));

        // An older client that only knows about `enabled` must not turn the
        // review gate off by omission.
        mockMvc.perform(patch("/api/subscription/automation")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.automationEnabled").value(false))
            .andExpect(jsonPath("$.approvalRequired").value(true));
    }

    @Test
    void aClaimReturnsTheFrozenPacketAndLeasesIt() throws Exception {
        User user = createLocalUser("auto-claim@example.com");
        String bearer = bearer(user);
        saveResume(bearer);
        saveRole(bearer, "Staff ML Engineer", "Northwind", 88, "auto-claim");
        subscribe(user, SubscriptionPlan.STARTER, true);
        automationService.sweep();

        JsonNode claimed = claim(bearer);

        assertEquals("CLAIMED", claimed.get("task").get("state").asText());
        assertEquals(1, claimed.get("task").get("attempts").asInt());
        assertEquals("CONFIRMED", claimed.get("application").get("run").get("state").asText());
        assertEquals(RESUME, claimed.get("application").get("packet").get("resumeContent").asText());
        assertEquals("https://example.com/jobs/auto-claim",
            claimed.get("application").get("packet").get("jobUrl").asText());

        // Only one task existed, so the queue is now empty.
        mockMvc.perform(post("/api/automation/tasks/claim").header("Authorization", bearer))
            .andExpect(status().isNoContent());
    }

    @Test
    void nothingQueuedMeansNoWorkToClaim() throws Exception {
        User user = createLocalUser("auto-empty@example.com");
        subscribe(user, SubscriptionPlan.STARTER, true);

        mockMvc.perform(post("/api/automation/tasks/claim")
                .header("Authorization", bearer(user)))
            .andExpect(status().isNoContent());
    }

    @Test
    void reportingASubmissionConsumesExactlyOneApplication() throws Exception {
        User user = createLocalUser("auto-submit@example.com");
        String bearer = bearer(user);
        saveResume(bearer);
        long jobId = saveRole(bearer, "Staff ML Engineer", "Northwind", 88, "auto-submit");
        subscribe(user, SubscriptionPlan.STARTER, true);
        automationService.sweep();
        long taskId = claim(bearer).get("task").get("id").asLong();

        mockMvc.perform(post("/api/automation/tasks/" + taskId + "/submitted")
                .header("Authorization", bearer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("SUBMITTED"));

        mockMvc.perform(get("/api/subscription").header("Authorization", bearer))
            .andExpect(jsonPath("$.used").value(1))
            .andExpect(jsonPath("$.inFlight").value(0))
            .andExpect(jsonPath("$.remaining").value(199));

        mockMvc.perform(get("/api/tracker/" + jobId).header("Authorization", bearer))
            .andExpect(jsonPath("$.job.status").value("APPLIED"));

        assertEquals(1, usageRepository.count());
    }

    @Test
    void reportingTheSameTaskTwiceStillConsumesOne() throws Exception {
        User user = createLocalUser("auto-idempotent@example.com");
        String bearer = bearer(user);
        saveResume(bearer);
        saveRole(bearer, "Staff ML Engineer", "Northwind", 88, "auto-twice");
        subscribe(user, SubscriptionPlan.STARTER, true);
        automationService.sweep();
        long taskId = claim(bearer).get("task").get("id").asLong();

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/automation/tasks/" + taskId + "/submitted")
                    .header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("SUBMITTED"));
        }

        assertEquals(1, usageRepository.count());
        mockMvc.perform(get("/api/subscription").header("Authorization", bearer))
            .andExpect(jsonPath("$.used").value(1));
    }

    @Test
    void aFailureCostsNothing() throws Exception {
        User user = createLocalUser("auto-failure@example.com");
        String bearer = bearer(user);
        saveResume(bearer);
        saveRole(bearer, "Staff ML Engineer", "Northwind", 88, "auto-failure");
        subscribe(user, SubscriptionPlan.STARTER, true);
        automationService.sweep();
        JsonNode claimed = claim(bearer);
        long taskId = claimed.get("task").get("id").asLong();
        long runId = claimed.get("application").get("run").get("id").asLong();

        report(bearer, taskId, "failed", "The form rejected the attached file.");

        mockMvc.perform(get("/api/subscription").header("Authorization", bearer))
            .andExpect(jsonPath("$.used").value(0))
            .andExpect(jsonPath("$.remaining").value(200));
        mockMvc.perform(get("/api/applications/" + runId).header("Authorization", bearer))
            .andExpect(jsonPath("$.run.state").value("FAILED"));
        assertEquals(0, usageRepository.count());
    }

    @Test
    void aBlockedFormIsRecordedWithItsReason() throws Exception {
        User user = createLocalUser("auto-blocked@example.com");
        String bearer = bearer(user);
        saveResume(bearer);
        saveRole(bearer, "Staff ML Engineer", "Northwind", 88, "auto-blocked");
        subscribe(user, SubscriptionPlan.STARTER, true);
        automationService.sweep();
        long taskId = claim(bearer).get("task").get("id").asLong();

        report(bearer, taskId, "blocked", "The form showed a CAPTCHA.");

        mockMvc.perform(get("/api/automation/tasks").header("Authorization", bearer))
            .andExpect(jsonPath("$[0].state").value("BLOCKED"))
            .andExpect(jsonPath("$[0].lastError").value("The form showed a CAPTCHA."));
        assertEquals(0, usageRepository.count());
    }

    @Test
    void pausingAutomationStopsClaims() throws Exception {
        User user = createLocalUser("auto-pause@example.com");
        String bearer = bearer(user);
        saveResume(bearer);
        saveRole(bearer, "Staff ML Engineer", "Northwind", 88, "auto-pause");
        subscribe(user, SubscriptionPlan.STARTER, true);
        automationService.sweep();

        Map<String, Object> body = Map.of("enabled", false);
        mockMvc.perform(patch("/api/subscription/automation")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.automationEnabled").value(false));

        mockMvc.perform(post("/api/automation/tasks/claim").header("Authorization", bearer))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("Automation is off")));
    }

    @Test
    void anotherAccountCannotClaimOrReportThisWork() throws Exception {
        User owner = createLocalUser("auto-owner@example.com");
        String ownerBearer = bearer(owner);
        saveResume(ownerBearer);
        saveRole(ownerBearer, "Staff ML Engineer", "Northwind", 88, "auto-owner");
        subscribe(owner, SubscriptionPlan.STARTER, true);
        automationService.sweep();
        long taskId = claim(ownerBearer).get("task").get("id").asLong();

        User stranger = createLocalUser("auto-stranger@example.com");
        String strangerBearer = bearer(stranger);
        subscribe(stranger, SubscriptionPlan.STARTER, true);

        mockMvc.perform(post("/api/automation/tasks/claim").header("Authorization", strangerBearer))
            .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/automation/tasks/" + taskId).header("Authorization", strangerBearer))
            .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/automation/tasks/" + taskId + "/approve")
                .header("Authorization", strangerBearer))
            .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/automation/tasks/" + taskId + "/skip")
                .header("Authorization", strangerBearer))
            .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/automation/tasks/" + taskId + "/submitted")
                .header("Authorization", strangerBearer))
            .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/automation/tasks/" + taskId + "/failed")
                .header("Authorization", strangerBearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"not mine\"}"))
            .andExpect(status().isNotFound());
    }

    @Test
    void unauthenticatedRequestsAreRefusedByTheSecurityChain() throws Exception {
        mockMvc.perform(get("/api/subscription"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value("Authentication required"));

        mockMvc.perform(get("/api/automation/tasks"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value("Authentication required"));
    }

    @Test
    void theDailyCeilingBoundsOneSweep() throws Exception {
        User user = createLocalUser("auto-daily@example.com");
        String bearer = bearer(user);
        saveResume(bearer);
        for (int i = 0; i < 25; i++) {
            saveRole(bearer, "Staff ML Engineer " + i, "Company " + i, 80 + (i % 10), "auto-daily-" + i);
        }
        subscribe(user, SubscriptionPlan.STARTER, true);

        assertEquals(22, automationService.sweep());
        mockMvc.perform(get("/api/subscription").header("Authorization", bearer))
            .andExpect(jsonPath("$.dailyUsed").value(22))
            .andExpect(jsonPath("$.inFlight").value(22));

        // The daily ceiling is reached, even though the month has plenty left.
        assertEquals(0, automationService.sweep());
    }

    @Test
    void aRoleIsOnlyEverAttemptedOnce() throws Exception {
        User user = createLocalUser("auto-once@example.com");
        String bearer = bearer(user);
        saveResume(bearer);
        saveRole(bearer, "Staff ML Engineer", "Northwind", 88, "auto-once");
        subscribe(user, SubscriptionPlan.STARTER, true);

        assertEquals(1, automationService.sweep());
        assertEquals(0, automationService.sweep());
        assertEquals(1, taskRepository.count());
    }

    @Test
    void aRoleTheAgentCouldNotUseIsRememberedAsSkipped() throws Exception {
        User user = createLocalUser("auto-skip@example.com");
        String bearer = bearer(user);
        saveResume(bearer);

        // A report whose job is not an object: the row saves — overall and the
        // report text are readable — but preparing a letter from it fails.
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("jobTitle", "Broken Report");
        body.put("company", "Contoso");
        body.put("jobUrl", "https://example.com/jobs/auto-skip");
        body.put("source", "PASTED");
        body.put("report", Map.of("overall", 88, "job", "not-an-object"));
        mockMvc.perform(post("/api/tracker")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isCreated());

        subscribe(user, SubscriptionPlan.STARTER, true);

        assertEquals(0, automationService.sweep());

        mockMvc.perform(get("/api/automation/tasks").header("Authorization", bearer))
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].state").value("SKIPPED"))
            .andExpect(jsonPath("$[0].lastError").isNotEmpty());

        // The skip is why the next sweep does not ask again.
        assertEquals(0, automationService.sweep());
    }

    @Test
    void deletingTheRoleKeepsTheApplicationItProduced() throws Exception {
        User user = createLocalUser("auto-ledger@example.com");
        String bearer = bearer(user);
        saveResume(bearer);
        long jobId = saveRole(bearer, "Staff ML Engineer", "Northwind", 88, "auto-ledger");
        subscribe(user, SubscriptionPlan.STARTER, true);
        automationService.sweep();
        long taskId = claim(bearer).get("task").get("id").asLong();
        mockMvc.perform(post("/api/automation/tasks/" + taskId + "/submitted")
                .header("Authorization", bearer))
            .andExpect(status().isOk());

        mockMvc.perform(delete("/api/tracker/" + jobId).header("Authorization", bearer))
            .andExpect(status().isOk());

        // The task went with the role; the ledger row did not, because the
        // application really was sent and the quota is not refunded.
        assertEquals(0, taskRepository.count());
        assertEquals(1, usageRepository.count());
        mockMvc.perform(get("/api/subscription").header("Authorization", bearer))
            .andExpect(jsonPath("$.used").value(1));
    }

    @Test
    void anAbandonedClaimIsRequeuedAndEventuallyBlocked() throws Exception {
        User user = createLocalUser("auto-lease@example.com");
        String bearer = bearer(user);
        saveResume(bearer);
        saveRole(bearer, "Staff ML Engineer", "Northwind", 88, "auto-lease");
        subscribe(user, SubscriptionPlan.STARTER, true);
        automationService.sweep();

        long taskId = claim(bearer).get("task").get("id").asLong();
        expireLease(taskId);
        automationService.sweep();
        assertEquals("QUEUED", stateOf(taskId));

        claim(bearer);
        expireLease(taskId);
        automationService.sweep();
        assertEquals("QUEUED", stateOf(taskId));

        claim(bearer);
        expireLease(taskId);
        automationService.sweep();

        assertEquals("BLOCKED", stateOf(taskId));
        assertEquals(0, usageRepository.count());
    }

    private JsonNode claim(String bearer) throws Exception {
        String response = mockMvc.perform(post("/api/automation/tasks/claim")
                .header("Authorization", bearer))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response);
    }

    private void report(String bearer, long taskId, String outcome, String reason) throws Exception {
        mockMvc.perform(post("/api/automation/tasks/" + taskId + "/" + outcome)
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("reason", reason))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value(outcome.toUpperCase()));
    }

    private void expireLease(long taskId) {
        ApplicationTask task = taskRepository.findById(taskId).orElseThrow();
        task.setLeaseUntil(Timestamps.now().minusMinutes(1));
        taskRepository.save(task);
    }

    private String stateOf(long taskId) {
        return taskRepository.findById(taskId).orElseThrow().getState();
    }

    private void saveResume(String bearer) throws Exception {
        Map<String, Object> body = Map.of("name", "priya.txt", "content", RESUME);
        mockMvc.perform(post("/api/resumes")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isCreated());
    }

    private long saveRole(String bearer, String title, String company, int overall, String slug) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("jobTitle", title);
        body.put("company", company);
        body.put("jobUrl", "https://example.com/jobs/" + slug);
        body.put("source", "PASTED");
        body.put("report", Map.of(
            "overall", overall,
            "job", Map.of(
                "title", title,
                "company", company,
                "description", "Own ranking and search relevance for a large corpus."),
            "evidence", List.of(Map.of(
                "requirement", "Search ranking",
                "quote", "Owned search ranking for 42M weekly queries; lifted NDCG@10 by 6.4%.",
                "strength", "strong"))));

        String response = mockMvc.perform(post("/api/tracker")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asLong();
    }

    private void subscribe(User user, SubscriptionPlan plan, boolean enabled) {
        subscribe(user, plan, enabled, false);
    }

    private void subscribe(User user, SubscriptionPlan plan, boolean enabled, boolean requireApproval) {
        subscriptionRepository.save(Subscription.builder()
            .userId(user.getId())
            .plan(plan.name())
            .status(SubscriptionStatus.ACTIVE.name())
            .automationEnabled(enabled)
            .requireApproval(requireApproval)
            .build());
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
