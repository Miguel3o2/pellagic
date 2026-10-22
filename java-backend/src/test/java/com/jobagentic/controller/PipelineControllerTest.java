package com.jobagentic.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.model.User;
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
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The plan endpoint: reachable only with a token, and only ever about the
 * caller's own roles.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PipelineControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JWTService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    /**
     * The message matters, not just the status.
     *
     * <p>The controller guards itself too, so an unauthenticated call would be
     * refused either way — with "this account no longer exists", because the
     * token's owner could not be found. The chain's own refusal says
     * "authentication required" instead, and asserting on that wording is what
     * proves {@code /api/pipeline} is private by configuration rather than only
     * by the code inside it. Drop the subtree from {@code SECURED_ENDPOINTS} and
     * this test fails while every other test still passes.
     */
    @Test
    void thePlanRequiresAToken() throws Exception {
        mockMvc.perform(get("/api/pipeline/plan"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value("Authentication required"));
    }

    @Test
    void anEmptyPipelineHasNoWorkAndNoError() throws Exception {
        User user = createLocalUser("pipeline-empty@example.com");

        JsonNode plan = plan(bearer(user));

        assertEquals(0, plan.get("dueCount").asInt());
        assertTrue(plan.get("items").isEmpty());
        assertTrue(!plan.get("generatedAt").asText().isBlank());
    }

    @Test
    void aSavedRoleShowsUpAsSomethingToDo() throws Exception {
        User user = createLocalUser("pipeline-save@example.com");
        saveRole(bearer(user), "Staff Engineer", "Atlas Search");

        JsonNode plan = plan(bearer(user));

        assertEquals(1, plan.get("items").size());
        assertEquals("SCORE", plan.get("items").get(0).get("action").asText());
    }

    @Test
    void thePlanIsOnlyEverTheCallersOwnRoles() throws Exception {
        User mine = createLocalUser("pipeline-mine@example.com");
        User theirs = createLocalUser("pipeline-theirs@example.com");
        long mineOne = saveRole(bearer(mine), "Staff Engineer", "Atlas Search");
        long mineTwo = saveRole(bearer(mine), "Senior Engineer", "Beacon");
        long theirsOne = saveRole(bearer(theirs), "Staff Engineer", "Atlas Search");

        Set<Long> listed = new HashSet<>();
        plan(bearer(mine)).get("items").forEach(item -> listed.add(item.get("id").asLong()));

        assertEquals(Set.of(mineOne, mineTwo), listed);
        assertTrue(!listed.contains(theirsOne), "another account's role must not appear in this plan");
    }

    private JsonNode plan(String bearer) throws Exception {
        String response = mockMvc.perform(get("/api/pipeline/plan").header("Authorization", bearer))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response);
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

        return objectMapper.readTree(response).get("id").asLong();
    }

    private User createLocalUser(String email) {
        return userRepository.save(User.builder()
            .email(email)
            .name("Pipeline Owner")
            .provider("LOCAL")
            .passwordHash(passwordEncoder.encode("password-1234"))
            .emailVerified(true)
            .build());
    }

    private String bearer(User user) {
        return "Bearer " + jwtService.generateToken(user);
    }
}
