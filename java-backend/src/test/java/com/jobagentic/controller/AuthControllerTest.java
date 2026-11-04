package com.jobagentic.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.TwoFactorAuthService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Drives the real auth flow end to end: sign up, verify the emailed code,
 * then use the returned JWT against a secured endpoint through the filter chain.
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TwoFactorAuthService twoFactorAuthService;

    @Test
    void registerVerifyThenReachSecuredEndpoint() throws Exception {
        String email = "candidate@example.com";
        register("Candidate One", email, "hunter2-hunter2");

        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        assertNotNull(user, "registration should persist the user");
        assertNotNull(user.getVerificationCode(), "registration should issue a verification code");
        assertFalse(user.getVerificationCode().matches("\\d{6}"),
            "the verification code must not be stored in the clear");

        // Issue a code and keep the plaintext, the way a user would receive it.
        String code = twoFactorAuthService.generateVerificationCode(user);
        userRepository.save(user);

        String verifyResponse = mockMvc.perform(post("/api/auth/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", email, "code", code))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token").isNotEmpty())
            .andReturn().getResponse().getContentAsString();

        String token = objectMapper.readTree(verifyResponse).get("token").asText();

        mockMvc.perform(post("/api/evaluate")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evaluationBody()))
            .andExpect(status().isOk());
    }

    @Test
    void rejectsAWrongVerificationCode() throws Exception {
        String email = "wrong-code@example.com";
        register("Wrong Code", email, "password-123");

        mockMvc.perform(post("/api/auth/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", email, "code", "000000"))))
            .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsWrongPassword() throws Exception {
        register("Someone", "someone@example.com", "correct-horse");

        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", "someone@example.com", "password", "wrong-password"))))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void allowsCorrectPasswordForVerifiedUser() throws Exception {
        String email = "verified@example.com";
        register("Verified", email, "password-123");

        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        user.setEmailVerified(true);
        user.setVerificationCode(null);
        userRepository.save(user);

        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", email, "password", "password-123"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void refusesDuplicateRegistration() throws Exception {
        register("Dup", "dup@example.com", "password123");

        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(registrationBody("Dup Again", "dup@example.com", "password123"))))
            .andExpect(status().isConflict());
    }

    @Test
    void refusesDuplicateRegistrationIgnoringCase() throws Exception {
        register("Case", "case.dup@example.com", "password123");

        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(registrationBody("Case Again", "CASE.DUP@example.com", "password123"))))
            .andExpect(status().isConflict());
    }

    @Test
    void registerRequiresAcceptingTheTerms() throws Exception {
        Map<String, Object> body = registrationBody("No Terms", "no-terms@example.com", "password123");
        body.remove("acceptedTerms");

        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(body)))
            .andExpect(status().isBadRequest());

        assertFalse(userRepository.existsByEmailIgnoreCase("no-terms@example.com"),
            "an unaccepted sign-up must not create an account");
    }

    @Test
    void registerRejectsAStaleTermsVersion() throws Exception {
        Map<String, Object> body = registrationBody("Stale", "stale-terms@example.com", "password123");
        body.put("termsVersion", "2020-01-01");

        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(body)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(containsString("changed")));

        assertFalse(userRepository.existsByEmailIgnoreCase("stale-terms@example.com"),
            "a stale form must not create an account");
    }

    @Test
    void registerRecordsTheTermsVersionAndTimestamp() throws Exception {
        register("Accepted", "accepted-terms@example.com", "password123");

        User user = userRepository.findByEmailIgnoreCase("accepted-terms@example.com").orElseThrow();
        assertEquals("test-terms-v1", user.getTermsVersion());
        assertNotNull(user.getTermsAcceptedAt());
    }

    @Test
    void uniqueIndexGuardsDuplicateEmailAtTheDatabaseLevel() {
        userRepository.saveAndFlush(User.builder().email("race@example.com").provider("LOCAL").build());

        assertThrows(DataIntegrityViolationException.class, () ->
            userRepository.saveAndFlush(User.builder().email("race@example.com").provider("LOCAL").build()));
    }

    @Test
    void refusesSecuredEndpointWithoutToken() throws Exception {        mockMvc.perform(post("/api/evaluate")
                .contentType(MediaType.APPLICATION_JSON)
                .content(evaluationBody()))
            .andExpect(status().is(not(200)));
    }

    @Test
    void returnsNotFoundForUnknownEndpoint() throws Exception {
        mockMvc.perform(get("/api/auth/status").param("email", "x@example.com"))
            .andExpect(status().isNotFound());
    }

    @Test
    void configReportsProvidersAndDelivery() throws Exception {
        mockMvc.perform(get("/api/config"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.providers").isArray())
            .andExpect(jsonPath("$.codeDelivery").value("console"))
            .andExpect(jsonPath("$.signupDomains").isArray())
            .andExpect(jsonPath("$.terms.version").value("test-terms-v1"));
    }

    private Map<String, Object> registrationBody(String name, String email, String password) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("email", email);
        body.put("password", password);
        body.put("termsVersion", "test-terms-v1");
        body.put("acceptedTerms", true);
        return body;
    }

    private void register(String name, String email, String password) throws Exception {
        Map<String, Object> body = registrationBody(name, email, password);

        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(body)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.requiresVerification").value(true));
    }

    private String json(Map<String, ?> body) throws Exception {
        return objectMapper.writeValueAsString(body);
    }

    private String evaluationBody() throws Exception {
        Map<String, Object> job = new LinkedHashMap<>();
        job.put("id", "test-role");
        job.put("company", "Test Co");
        job.put("title", "ML Engineer");
        job.put("seniority", "Senior");
        job.put("domain", "Search");
        job.put("description", "We need scikit-learn and Kubernetes for ranking work.");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("resumeText", "Alex Doe\nalex@example.com\n\nSKILLS\nsklearn, k8s, Python\n");
        body.put("resumeName", "alex.txt");
        body.put("job", job);
        return objectMapper.writeValueAsString(body);
    }
}
