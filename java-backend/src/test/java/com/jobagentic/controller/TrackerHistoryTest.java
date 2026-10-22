package com.jobagentic.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.model.User;
import com.jobagentic.repository.TrackedJobEventRepository;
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
import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The pipeline's memory: a role's history, and the one date the pipeline hangs
 * off.
 *
 * <p>These exist because of a specific defect the row alone made possible:
 * {@code updatedAt} moves for reasons that have nothing to do with the pipeline
 * (editing a note, scoring the role again), so "applied nine days ago" could not
 * be answered and a follow-up could not be timed. The test that matters most is
 * {@link #editingNotesDoesNotDisturbThePipeline()}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TrackerHistoryTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TrackedJobEventRepository eventRepository;

    @Autowired
    private JWTService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void savingARoleRecordsWhereItStarted() throws Exception {
        User user = createLocalUser("history-create@example.com");
        long id = saveRole(bearer(user), "Staff Engineer", "Atlas Search");

        mockMvc.perform(get("/api/tracker/" + id + "/events").header("Authorization", bearer(user)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].kind").value("CREATED"))
            .andExpect(jsonPath("$[0].toStatus").value("SAVED"))
            .andExpect(jsonPath("$[0].at").isNotEmpty());
    }

    @Test
    void movingToAppliedStampsTheDateAndRecordsTheMove() throws Exception {
        User user = createLocalUser("history-apply@example.com");
        long id = saveRole(bearer(user), "Staff Engineer", "Atlas Search");

        patchStatus(bearer(user), id, "APPLIED", null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.appliedAt").isNotEmpty());

        mockMvc.perform(get("/api/tracker/" + id + "/events").header("Authorization", bearer(user)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(2)))
            .andExpect(jsonPath("$[1].kind").value("STATUS_CHANGE"))
            .andExpect(jsonPath("$[1].fromStatus").value("SAVED"))
            .andExpect(jsonPath("$[1].toStatus").value("APPLIED"));
    }

    /**
     * The defect this whole slice exists for. A note edit resends the status the
     * role already had; it must not touch the history, and above all it must not
     * reset the clock the follow-up is measured against.
     */
    @Test
    void editingNotesDoesNotDisturbThePipeline() throws Exception {
        User user = createLocalUser("history-notes@example.com");
        long id = saveRole(bearer(user), "Staff Engineer", "Atlas Search");

        String appliedAt = patchStatus(bearer(user), id, "APPLIED", null)
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        String stamped = objectMapper.readTree(appliedAt).get("appliedAt").asText();
        assertTrue(!stamped.isBlank(), "applying should stamp the date it happened");

        String edited = patchStatus(bearer(user), id, "APPLIED", "Called the recruiter.")
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();

        assertEquals(stamped, objectMapper.readTree(edited).get("appliedAt").asText(),
            "editing a note must not move the day the application was sent");
        assertEquals(2, eventRepository.findByTrackedJobIdOrderByCreatedAtAscIdAsc(id).size(),
            "a note edit is not a pipeline event");
    }

    @Test
    void movingOnKeepsTheDateItWasApplied() throws Exception {
        User user = createLocalUser("history-move-on@example.com");
        long id = saveRole(bearer(user), "Staff Engineer", "Atlas Search");

        String applied = patchStatus(bearer(user), id, "APPLIED", null)
            .andReturn().getResponse().getContentAsString();
        String stamped = objectMapper.readTree(applied).get("appliedAt").asText();

        String interviewing = patchStatus(bearer(user), id, "INTERVIEWING", null)
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();

        assertEquals(stamped, objectMapper.readTree(interviewing).get("appliedAt").asText(),
            "an application that got an interview was still sent on the day it was sent");
    }

    @Test
    void returningToAppliedRestartsTheWait() throws Exception {
        User user = createLocalUser("history-reapply@example.com");
        long id = saveRole(bearer(user), "Staff Engineer", "Atlas Search");

        patchStatus(bearer(user), id, "APPLIED", null).andExpect(status().isOk());
        patchStatus(bearer(user), id, "INTERVIEWING", null).andExpect(status().isOk());
        patchStatus(bearer(user), id, "APPLIED", null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.appliedAt").isNotEmpty());

        mockMvc.perform(get("/api/tracker/" + id + "/events").header("Authorization", bearer(user)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(4)))
            .andExpect(jsonPath("$[3].fromStatus").value("INTERVIEWING"))
            .andExpect(jsonPath("$[3].toStatus").value("APPLIED"));
    }

    @Test
    void anotherAccountCannotReadTheHistory() throws Exception {
        User owner = createLocalUser("history-owner@example.com");
        User stranger = createLocalUser("history-stranger@example.com");
        long id = saveRole(bearer(owner), "Staff Engineer", "Atlas Search");

        mockMvc.perform(get("/api/tracker/" + id + "/events").header("Authorization", bearer(stranger)))
            .andExpect(status().isNotFound());
    }

    @Test
    void deletingARoleTakesItsHistoryWithIt() throws Exception {
        User user = createLocalUser("history-delete@example.com");
        long id = saveRole(bearer(user), "Staff Engineer", "Atlas Search");

        mockMvc.perform(delete("/api/tracker/" + id).header("Authorization", bearer(user)))
            .andExpect(status().isOk());

        assertTrue(eventRepository.findByTrackedJobIdOrderByCreatedAtAscIdAsc(id).isEmpty(),
            "the foreign key cascades, so history cannot outlive the role it describes");
    }

    private org.springframework.test.web.servlet.ResultActions patchStatus(
        String bearer, long id, String status, String notes) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", status);
        if (notes != null) {
            body.put("notes", notes);
        }
        return mockMvc.perform(patch("/api/tracker/" + id)
            .header("Authorization", bearer)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(body)));
    }

    private long saveRole(String bearer, String title, String company) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("jobTitle", title);
        body.put("company", company);
        body.put("source", "PASTED");

        String response = mockMvc.perform(post("/api/tracker")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();

        JsonNode saved = objectMapper.readTree(response);
        assertNotNull(saved.get("id"));
        return saved.get("id").asLong();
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
}
