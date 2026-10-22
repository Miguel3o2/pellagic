package com.jobagentic.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.model.User;
import com.jobagentic.repository.ApplicationProfileRepository;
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

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The answers the extension is allowed to repeat.
 *
 * <p>The important assertions are the negative ones: an empty profile is
 * incomplete rather than conveniently filled in, and an unrecognised answer is
 * refused rather than coerced.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApplicationProfileTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ApplicationProfileRepository profileRepository;

    @Autowired
    private JWTService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void anEmptyProfileNamesWhatIsStillNeeded() throws Exception {
        User user = createLocalUser("profile-empty@example.com");

        mockMvc.perform(get("/api/application-profile")
                .header("Authorization", bearer(user)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.complete").value(false))
            .andExpect(jsonPath("$.missing", hasSize(6)))
            .andExpect(jsonPath("$.missing[0]").value("First name"))
            .andExpect(jsonPath("$.email").value("profile-empty@example.com"))
            .andExpect(jsonPath("$.firstName").value(nullValue()));
    }

    @Test
    void savingTheAnswersMakesTheProfileComplete() throws Exception {
        User user = createLocalUser("profile-full@example.com");

        mockMvc.perform(put("/api/application-profile")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(fullProfile())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.complete").value(true))
            .andExpect(jsonPath("$.missing", hasSize(0)))
            .andExpect(jsonPath("$.firstName").value("Priya"))
            .andExpect(jsonPath("$.lastName").value("Raman"))
            // A bare domain is stored with a scheme, because that is what the
            // customer meant and what a form will accept.
            .andExpect(jsonPath("$.linkedinUrl").value("https://linkedin.com/in/priyaraman"))
            .andExpect(jsonPath("$.workAuthorized").value("YES"))
            .andExpect(jsonPath("$.requiresSponsorship").value("NO"));

        mockMvc.perform(get("/api/application-profile")
                .header("Authorization", bearer(user)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.complete").value(true))
            .andExpect(jsonPath("$.phone").value("+41 79 555 01 23"));
    }

    @Test
    void clearingAnAnswerMakesItIncompleteAgain() throws Exception {
        User user = createLocalUser("profile-clear@example.com");
        String bearer = bearer(user);
        mockMvc.perform(put("/api/application-profile")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(fullProfile())))
            .andExpect(status().isOk());

        Map<String, Object> cleared = fullProfile();
        cleared.put("phone", "   ");
        mockMvc.perform(put("/api/application-profile")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(cleared)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.complete").value(false))
            .andExpect(jsonPath("$.missing", hasSize(1)))
            .andExpect(jsonPath("$.missing[0]").value("Phone number"))
            .andExpect(jsonPath("$.phone").value(nullValue()));
    }

    @Test
    void anAnswerOutsideTheThreeStatesIsRefused() throws Exception {
        User user = createLocalUser("profile-bad@example.com");
        long before = profileRepository.count();
        Map<String, Object> body = fullProfile();
        body.put("workAuthorized", "MAYBE");

        mockMvc.perform(put("/api/application-profile")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message", containsString("Work authorization must be one of")));

        // The refusal must not have written a half-profile.
        assertEquals(before, profileRepository.count());
    }

    @Test
    void anOverlongAnswerIsRefused() throws Exception {
        User user = createLocalUser("profile-long@example.com");
        Map<String, Object> body = fullProfile();
        body.put("firstName", "A".repeat(121));

        mockMvc.perform(put("/api/application-profile")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message", containsString("First name is too long")));
    }

    @Test
    void anotherAccountSeesItsOwnEmptyProfile() throws Exception {
        User owner = createLocalUser("profile-owner@example.com");
        mockMvc.perform(put("/api/application-profile")
                .header("Authorization", bearer(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(fullProfile())))
            .andExpect(status().isOk());

        User stranger = createLocalUser("profile-stranger@example.com");
        mockMvc.perform(get("/api/application-profile")
                .header("Authorization", bearer(stranger)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.complete").value(false))
            .andExpect(jsonPath("$.firstName").value(nullValue()));
    }

    @Test
    void unauthenticatedReadsAndWritesAreRefused() throws Exception {
        mockMvc.perform(get("/api/application-profile"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value("Authentication required"));

        mockMvc.perform(put("/api/application-profile")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isUnauthorized());
    }

    private Map<String, Object> fullProfile() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("firstName", "Priya");
        body.put("lastName", "Raman");
        body.put("phone", "+41 79 555 01 23");
        body.put("location", "Zürich, Switzerland");
        body.put("linkedinUrl", "linkedin.com/in/priyaraman");
        body.put("githubUrl", "https://github.com/priyaraman");
        body.put("websiteUrl", "");
        body.put("workAuthorized", "YES");
        body.put("requiresSponsorship", "NO");
        body.put("salaryExpectation", "CHF 165,000");
        body.put("noticePeriod", "3 months");
        body.put("heardAboutUs", "The company's careers page");
        return body;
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
