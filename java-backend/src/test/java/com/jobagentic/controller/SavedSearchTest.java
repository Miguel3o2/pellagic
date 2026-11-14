package com.jobagentic.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.model.SavedSearch;
import com.jobagentic.model.User;
import com.jobagentic.repository.SavedSearchRepository;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.JWTService;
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
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Saved views of the feed: the account owns them, the feed's own rules decide
 * what a filter may be, and the unsubscribe link works without a session
 * because its random token is the capability.
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class SavedSearchTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SavedSearchRepository savedSearchRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JWTService jwtService;

    @BeforeEach
    void clearSavedSearches() {
        // A saved search belongs to an account, and the cap counts rows, so a
        // test must not inherit another test's rows.
        savedSearchRepository.deleteAll();
    }

    @Test
    void savedSearchesRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/saved-searches")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/saved-searches")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void anAccountCanCreateListUpdateAndDeleteASavedSearch() throws Exception {
        User user = createLocalUser("saved.owner@example.com");
        String bearer = bearer(user);

        Map<String, Object> body = filters("UK backend");
        body.put("query", "Backend");
        body.put("location", "London");
        body.put("provider", "jooble");
        body.put("workMode", "remote");
        body.put("postedWithinDays", 14);
        body.put("salaryOnly", true);
        body.put("minSalary", 60000);
        body.put("salaryCurrency", "gbp");

        String created = mockMvc.perform(post("/api/saved-searches")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.name").value("UK backend"))
            // The raw value is stored, not the feed's LIKE pattern.
            .andExpect(jsonPath("$.query").value("Backend"))
            .andExpect(jsonPath("$.provider").value("jooble"))
            .andExpect(jsonPath("$.workMode").value("REMOTE"))
            .andExpect(jsonPath("$.salaryCurrency").value("GBP"))
            .andExpect(jsonPath("$.digestEnabled").value(true))
            .andReturn().getResponse().getContentAsString();

        long id = objectMapper.readTree(created).get("id").asLong();

        mockMvc.perform(get("/api/saved-searches")
                .header("Authorization", bearer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].id").value(id));

        Map<String, Object> renamed = filters("UK backend, senior");
        renamed.put("query", "Backend");
        renamed.put("digestEnabled", false);
        mockMvc.perform(put("/api/saved-searches/" + id)
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(renamed)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.name").value("UK backend, senior"))
            .andExpect(jsonPath("$.digestEnabled").value(false));

        mockMvc.perform(delete("/api/saved-searches/" + id)
                .header("Authorization", bearer))
            .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/saved-searches")
                .header("Authorization", bearer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void anotherAccountCannotReadOrChangeASavedSearch() throws Exception {
        User owner = createLocalUser("saved.owner.two@example.com");
        User other = createLocalUser("saved.other@example.com");

        String created = mockMvc.perform(post("/api/saved-searches")
                .header("Authorization", bearer(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(filters("Owner only"))))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(created).get("id").asLong();

        mockMvc.perform(get("/api/saved-searches")
                .header("Authorization", bearer(other)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(put("/api/saved-searches/" + id)
                .header("Authorization", bearer(other))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(filters("Hijacked"))))
            .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/saved-searches/" + id)
                .header("Authorization", bearer(other)))
            .andExpect(status().isNotFound());

        // The owner's row is untouched.
        assertEquals("Owner only", savedSearchRepository.findById(id).orElseThrow().getName());
    }

    @Test
    void theTwentyFirstSavedSearchIsRefused() throws Exception {
        User user = createLocalUser("saved.cap@example.com");
        String bearer = bearer(user);

        for (int i = 1; i <= 20; i++) {
            mockMvc.perform(post("/api/saved-searches")
                    .header("Authorization", bearer)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(filters("Search " + i))))
                .andExpect(status().isCreated());
        }

        mockMvc.perform(post("/api/saved-searches")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(filters("One too many"))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message", containsString("up to 20 saved searches")));

        assertEquals(20, savedSearchRepository.countByUserId(user.getId()));
    }

    @Test
    void aSavedSearchRejectsFiltersTheFeedWouldReject() throws Exception {
        User user = createLocalUser("saved.invalid@example.com");
        String bearer = bearer(user);

        Map<String, Object> blankName = filters("");
        mockMvc.perform(post("/api/saved-searches")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(blankName)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message", containsString("name")));

        Map<String, Object> badMode = filters("Bad mode");
        badMode.put("workMode", "MOON");
        mockMvc.perform(post("/api/saved-searches")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(badMode)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message", containsString("REMOTE, HYBRID or ONSITE")));

        Map<String, Object> floorWithoutCurrency = filters("Floor only");
        floorWithoutCurrency.put("minSalary", 50000);
        mockMvc.perform(post("/api/saved-searches")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(floorWithoutCurrency)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message", containsString("does not convert pay")));

        Map<String, Object> badWindow = filters("Bad window");
        badWindow.put("postedWithinDays", 0);
        mockMvc.perform(post("/api/saved-searches")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(badWindow)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message", containsString("between 1 and 365 days")));

        assertEquals(0, savedSearchRepository.countByUserId(user.getId()));
    }

    @Test
    void theUnsubscribeLinkIsPublicAndOnlyTurnsOffThatSearch() throws Exception {
        User user = createLocalUser("saved.unsubscribe@example.com");
        String bearer = bearer(user);

        String created = mockMvc.perform(post("/api/saved-searches")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(filters("Emailed search"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.digestEnabled").value(true))
            .andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(created).get("id").asLong();

        SavedSearch saved = savedSearchRepository.findById(id).orElseThrow();
        String token = saved.getDigestToken();
        assertTrue(token != null && token.length() >= 32, "the token must be unguessable");

        // No Authorization header: the random token is the capability.
        mockMvc.perform(post("/api/saved-searches/digest/unsubscribe").param("token", token))
            .andExpect(status().isOk());

        SavedSearch after = savedSearchRepository.findById(id).orElseThrow();
        assertFalse(after.isDigestEnabled(), "the email is off");
        assertEquals("Emailed search", after.getName(), "the view is kept");

        mockMvc.perform(post("/api/saved-searches/digest/unsubscribe")
                .param("token", "not-a-real-token"))
            .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/saved-searches/digest/unsubscribe"))
            .andExpect(status().isNotFound());
    }

    private static Map<String, Object> filters(String name) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("digestEnabled", true);
        return body;
    }

    private User createLocalUser(String email) {
        return userRepository.save(User.builder()
            .email(email)
            .name("Saved Search Owner")
            .provider("LOCAL")
            .passwordHash(passwordEncoder.encode("password-1234"))
            .emailVerified(true)
            .build());
    }

    private String bearer(User user) {
        return "Bearer " + jwtService.generateToken(user);
    }
}
