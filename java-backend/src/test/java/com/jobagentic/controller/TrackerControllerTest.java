package com.jobagentic.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.model.TrackedJob;
import com.jobagentic.model.User;
import com.jobagentic.repository.TrackedJobRepository;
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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The tracker API: saving roles, the pipeline around them, and the guarantee
 * that one account can never see or touch another's history.
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class TrackerControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TrackedJobRepository trackedJobRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JWTService jwtService;

    @Test
    void theTrackerRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/tracker")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/tracker").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void aRoleCanBeSavedBeforeItIsEverScored() throws Exception {
        User user = createLocalUser("tracker.unscored@example.com");

        mockMvc.perform(post("/api/tracker")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of(
                    "jobTitle", "Staff Machine Learning Engineer",
                    "company", "Atlas Search",
                    "source", "LIBRARY"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.jobTitle").value("Staff Machine Learning Engineer"))
            .andExpect(jsonPath("$.status").value("SAVED"))
            .andExpect(jsonPath("$.source").value("LIBRARY"))
            .andExpect(jsonPath("$.hasReport").value(false));

        // Nulls are asserted against the row, not the JSON, so the test does not
        // depend on how the serializer treats absent fields.
        TrackedJob stored = onlyRowFor(user);
        assertEquals(null, stored.getOverall());
        assertEquals(null, stored.getReportJson());
        assertEquals("SAVED", stored.getStatus());
    }

    @Test
    void savingTheSamePostingTwiceRefreshesOneRow() throws Exception {
        User user = createLocalUser("tracker.upsert@example.com");
        String body = json(Map.of(
            "jobTitle", "Staff Machine Learning Engineer",
            "company", "Atlas Search",
            "jobUrl", "https://example.com/atlas/staff-ml"));

        mockMvc.perform(post("/api/tracker")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isCreated());

        mockMvc.perform(post("/api/tracker")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isOk());

        assertEquals(1, trackedJobRepository.countByUserId(user.getId()),
            "re-saving the same posting must refresh the row, not add a second");
    }

    /** Saving from a finished evaluation: nothing is repeated, all of it is kept. */
    @Test
    void aReportIsStoredVerbatimAndItsScoreSurfaced() throws Exception {
        User user = createLocalUser("tracker.report@example.com");
        Map<String, Object> report = sampleReport();
        String body = json(Map.of("report", report, "source", "EVALUATION"));

        String created = mockMvc.perform(post("/api/tracker")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isCreated())
            // Identity falls back to the report, so the client does not repeat it.
            .andExpect(jsonPath("$.jobTitle").value("Staff Machine Learning Engineer"))
            .andExpect(jsonPath("$.company").value("Atlas Search"))
            .andExpect(jsonPath("$.overall").value(88))
            .andExpect(jsonPath("$.confidence").value(71))
            .andExpect(jsonPath("$.verdict").value("strong"))
            .andExpect(jsonPath("$.resumeName").value("cv.pdf"))
            .andExpect(jsonPath("$.hasReport").value(true))
            .andReturn().getResponse().getContentAsString();

        long id = objectMapper.readTree(created).path("id").asLong();

        // The stored JSON is the report that was sent, unchanged.
        TrackedJob stored = trackedJobRepository.findById(id).orElseThrow();
        JsonNode expected = objectMapper.valueToTree(report);
        assertEquals(expected, objectMapper.readTree(stored.getReportJson()));
        assertEquals("Own retrieval and ranking for our jobs marketplace.", stored.getJobDescription());

        mockMvc.perform(get("/api/tracker/" + id).header("Authorization", bearer(user)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.job.status").value("SAVED"))
            .andExpect(jsonPath("$.jobDescription").value("Own retrieval and ranking for our jobs marketplace."))
            .andExpect(jsonPath("$.report.overall").value(88))
            .andExpect(jsonPath("$.report.job.title").value("Staff Machine Learning Engineer"))
            .andExpect(jsonPath("$.report.notes[0]").value("read me"));
    }

    @Test
    void aRoleMovesAlongThePipelineAndNotesCanBeCleared() throws Exception {
        User user = createLocalUser("tracker.pipeline@example.com");
        long id = saveSimpleRole(user, "tracker.pipeline-role");

        mockMvc.perform(patch("/api/tracker/" + id)
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("status", "applied", "notes", "  recruiter call Tuesday  "))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("APPLIED"))
            .andExpect(jsonPath("$.notes").value("recruiter call Tuesday"));

        mockMvc.perform(patch("/api/tracker/" + id)
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("status", "OFFER", "notes", ""))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("OFFER"));

        assertEquals(null, trackedJobRepository.findById(id).orElseThrow().getNotes(),
            "an empty note must clear the previous one");
    }

    @Test
    void anUnknownStatusIsRefused() throws Exception {
        User user = createLocalUser("tracker.badstatus@example.com");
        long id = saveSimpleRole(user, "tracker.badstatus-role");

        mockMvc.perform(patch("/api/tracker/" + id)
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("status", "banana"))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message", containsString("Unknown status")));

        assertEquals("SAVED", trackedJobRepository.findById(id).orElseThrow().getStatus());
    }

    @Test
    void movingARoleRequiresAStatus() throws Exception {
        User user = createLocalUser("tracker.nostatus@example.com");
        long id = saveSimpleRole(user, "tracker.nostatus-role");

        mockMvc.perform(patch("/api/tracker/" + id)
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message", containsString("A status is required")));
    }

    /**
     * Regression. Browsers send an Origin header on a same-origin PATCH as well
     * as on cross-origin ones, so a method missing from the CORS allow-list is
     * refused by the CORS filter with a flat 403 — indistinguishable, from the
     * client's side, from an authorization failure. That is exactly how moving a
     * role along the pipeline failed the first time it was driven in a browser.
     */
    @Test
    void movingARoleWithAnOriginHeaderIsNotRefusedByCors() throws Exception {
        User user = createLocalUser("tracker.cors@example.com");
        long id = saveSimpleRole(user, "tracker.cors-role");

        mockMvc.perform(patch("/api/tracker/" + id)
                .header("Authorization", bearer(user))
                .header("Origin", "http://localhost:5173")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("status", "APPLIED"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("APPLIED"));
    }

    @Test
    void aRoleNeedsAtLeastATitleOrACompany() throws Exception {
        User user = createLocalUser("tracker.nameless@example.com");

        mockMvc.perform(post("/api/tracker")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message", containsString("at least a job title")));
    }

    @Test
    void anotherAccountCannotSeeOrTouchYourRows() throws Exception {
        User owner = createLocalUser("tracker.owner@example.com");
        User stranger = createLocalUser("tracker.stranger@example.com");
        long id = saveSimpleRole(owner, "tracker.private-role");

        mockMvc.perform(get("/api/tracker").header("Authorization", bearer(stranger)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(0));

        mockMvc.perform(get("/api/tracker/" + id).header("Authorization", bearer(stranger)))
            .andExpect(status().isNotFound());

        mockMvc.perform(patch("/api/tracker/" + id)
                .header("Authorization", bearer(stranger))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("status", "REJECTED"))))
            .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/tracker/" + id).header("Authorization", bearer(stranger)))
            .andExpect(status().isNotFound());

        assertEquals("SAVED", trackedJobRepository.findById(id).orElseThrow().getStatus(),
            "a rejected request must not have changed the owner's row");
        assertTrue(trackedJobRepository.findByIdAndUserId(id, owner.getId()).isPresent());
    }

    @Test
    void removingARoleLeavesTheOthers() throws Exception {
        User user = createLocalUser("tracker.remove@example.com");
        long first = saveSimpleRole(user, "tracker.remove-first");
        saveSimpleRole(user, "tracker.remove-second");

        mockMvc.perform(delete("/api/tracker/" + first).header("Authorization", bearer(user)))
            .andExpect(status().isOk());

        mockMvc.perform(delete("/api/tracker/" + first).header("Authorization", bearer(user)))
            .andExpect(status().isNotFound());

        assertEquals(1, trackedJobRepository.countByUserId(user.getId()));
    }

    /** Deleting an account must not strand its history in the table. */
    @Test
    void deletingAnAccountRemovesItsTrackedRoles() throws Exception {
        User user = createLocalUser("tracker.cascade@example.com");
        saveSimpleRole(user, "tracker.cascade-role");
        assertTrue(trackedJobRepository.countByUserId(user.getId()) > 0);

        mockMvc.perform(delete("/api/auth/account")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", "tracker.cascade@example.com", "password", "password-1234"))))
            .andExpect(status().isOk());

        assertEquals(0, trackedJobRepository.countByUserId(user.getId()),
            "the foreign key's ON DELETE CASCADE should have taken the rows with the account");
    }

    @Test
    void importingAListKeepsSourceEasyApplyAndPostedDate() throws Exception {
        User user = createLocalUser("tracker.import@example.com");

        mockMvc.perform(post("/api/tracker/import")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of(
                    "source", "LINKEDIN",
                    "jobs", List.of(
                        Map.of(
                            "jobTitle", "Senior Product Designer",
                            "company", "Northstar",
                            "location", "Remote",
                            "jobUrl", "https://example.com/roles/1",
                            "easyApply", true,
                            "postedAt", "2026-11-08"),
                        Map.of(
                            "jobTitle", "Staff Engineer",
                            "company", "Current",
                            "location", "London",
                            "jobUrl", "https://example.com/roles/2",
                            "easyApply", false,
                            "postedAt", "2026-11-07"))))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(2))
            .andExpect(jsonPath("$.created").value(2))
            .andExpect(jsonPath("$.updated").value(0))
            .andExpect(jsonPath("$.failed").value(0));

        List<TrackedJob> rows = trackedJobRepository.findByUserIdOrderByUpdatedAtDescIdDesc(user.getId());
        assertEquals(2, rows.size());
        TrackedJob easy = rows.stream()
            .filter((row) -> "Senior Product Designer".equals(row.getJobTitle()))
            .findFirst()
            .orElseThrow();
        assertEquals("LINKEDIN", easy.getSource());
        assertTrue(easy.isEasyApply());
        assertEquals("2026-11-08", easy.getPostedAt().toString());

        mockMvc.perform(get("/api/tracker").header("Authorization", bearer(user)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].easyApply").value(false))
            .andExpect(jsonPath("$[0].postedAt").value("2026-11-07"))
            .andExpect(jsonPath("$[1].easyApply").value(true))
            .andExpect(jsonPath("$[1].postedAt").value("2026-11-08"));
    }

    @Test
    void reimportingAnAppliedRoleDoesNotResetItsStatus() throws Exception {
        User user = createLocalUser("tracker.import-status@example.com");
        long id = saveSimpleRole(user, "Applied Role");

        mockMvc.perform(patch("/api/tracker/" + id)
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("status", "APPLIED"))))
            .andExpect(status().isOk());

        mockMvc.perform(post("/api/tracker/import")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of(
                    "source", "INDEED",
                    "jobs", List.of(Map.of(
                        "jobTitle", "Applied Role",
                        "company", "Example Co",
                        "easyApply", true))))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.updated").value(1))
            .andExpect(jsonPath("$.created").value(0));

        TrackedJob stored = trackedJobRepository.findById(id).orElseThrow();
        assertEquals("APPLIED", stored.getStatus(),
            "a re-import must refresh the posting, not move the pipeline backwards");
        assertTrue(stored.isEasyApply());
        assertEquals("INDEED", stored.getSource());
    }

    @Test
    void aBadImportRowDoesNotRollBackTheGoodOnes() throws Exception {
        User user = createLocalUser("tracker.import-partial@example.com");

        mockMvc.perform(post("/api/tracker/import")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of(
                    "source", "INDEED",
                    "jobs", List.of(
                        Map.of("jobTitle", "Data Engineer", "company", "Northstar"),
                        Map.of("jobTitle", "", "company", ""),
                        Map.of("jobTitle", "Platform Engineer", "company", "Current"))))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(3))
            .andExpect(jsonPath("$.created").value(2))
            .andExpect(jsonPath("$.failed").value(1))
            .andExpect(jsonPath("$.errors[0]", containsString("at least a job title")));

        assertEquals(2, trackedJobRepository.countByUserId(user.getId()),
            "the two valid rows must survive the malformed one");
    }

    @Test
    void anImportBatchIsBounded() throws Exception {
        User user = createLocalUser("tracker.import-limit@example.com");
        List<Map<String, Object>> jobs = java.util.stream.IntStream.range(0, 201)
            .mapToObj((index) -> Map.<String, Object>of(
                "jobTitle", "Role " + index,
                "company", "Example Co"))
            .toList();

        mockMvc.perform(post("/api/tracker/import")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("source", "IMPORTED", "jobs", jobs))))
            .andExpect(status().isBadRequest());

        assertEquals(0, trackedJobRepository.countByUserId(user.getId()));
    }

    @Test
    void theListPutsTheMostRecentlyChangedRoleFirst() throws Exception {
        User user = createLocalUser("tracker.order@example.com");
        saveSimpleRole(user, "tracker.order-first");
        long second = saveSimpleRole(user, "tracker.order-second");

        String listed = mockMvc.perform(get("/api/tracker").header("Authorization", bearer(user)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2))
            .andReturn().getResponse().getContentAsString();

        JsonNode rows = objectMapper.readTree(listed);
        assertEquals(second, rows.get(0).path("id").asLong());
    }

    private long saveSimpleRole(User user, String title) throws Exception {
        String created = mockMvc.perform(post("/api/tracker")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("jobTitle", title, "company", "Example Co"))))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(created).path("id").asLong();
    }

    private TrackedJob onlyRowFor(User user) {
        List<TrackedJob> rows = trackedJobRepository.findByUserIdOrderByUpdatedAtDescIdDesc(user.getId());
        assertEquals(1, rows.size());
        return rows.get(0);
    }

    /** The shape the frontend posts back after an evaluation. */
    private Map<String, Object> sampleReport() {
        Map<String, Object> job = new LinkedHashMap<>();
        job.put("id", "atlas-staff-ml");
        job.put("title", "Staff Machine Learning Engineer");
        job.put("company", "Atlas Search");
        job.put("location", "San Francisco");
        job.put("description", "Own retrieval and ranking for our jobs marketplace.");

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("id", "atlas-staff-ml-1");
        report.put("createdAt", "2026-10-19T10:00:00.000Z");
        report.put("job", job);
        report.put("resumeName", "cv.pdf");
        report.put("overall", 88);
        report.put("confidence", 71);
        report.put("verdict", "strong");
        report.put("axes", List.of());
        report.put("keywords", List.of());
        report.put("evidence", List.of());
        report.put("ats", List.of());
        report.put("actions", List.of());
        report.put("notes", List.of("read me"));
        return report;
    }

    private User createLocalUser(String email) {
        return userRepository.save(User.builder()
            .email(email)
            .name("Tracker Owner")
            .provider("LOCAL")
            .passwordHash(passwordEncoder.encode("password-1234"))
            .emailVerified(true)
            .build());
    }

    private String bearer(User user) {
        return "Bearer " + jwtService.generateToken(user);
    }

    private String json(Map<String, ?> body) throws Exception {
        return objectMapper.writeValueAsString(new LinkedHashMap<>(body));
    }

    /** Guards the fixture above against a report shape that stops round-tripping. */
    @Test
    void theSampleReportSerializes() {
        JsonNode node = objectMapper.valueToTree(sampleReport());
        assertNotNull(node.get("overall"));
        assertFalse(node.get("job").path("description").asText().isBlank());
    }
}
