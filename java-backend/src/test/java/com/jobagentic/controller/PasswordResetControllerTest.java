package com.jobagentic.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.JWTService;
import com.jobagentic.service.PasswordResetService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Forgetting a password, and what that is allowed to give away.
 *
 * <p>Most of this file is about two things the reset must not do: hand out a
 * different answer depending on whether an address is registered here, and leave
 * the sessions that were open before the reset still working. The rest is the
 * happy path, which is short.
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class PasswordResetControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JWTService jwtService;

    @Autowired
    private PasswordResetService passwordResetService;

    /* ---------------------------------------------------------------- *
     * Starting a reset
     * ---------------------------------------------------------------- */

    @Test
    void forgotPasswordAnswersTheSameForAnAddressWithNoAccount() throws Exception {
        mockMvc.perform(post("/api/auth/forgot-password")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", "stranger-to-us@example.com"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.message", containsString("If that address has an account")));

        assertTrue(userRepository.findByEmailIgnoreCase("stranger-to-us@example.com").isEmpty(),
            "asking about an address must not create anything");
    }

    /**
     * The code has to be in the email and nowhere else. A reset code in the
     * database in the clear is a reset code for whoever reads the database.
     */
    @Test
    void forgotPasswordStoresAHashAndNotTheCode() throws Exception {
        User user = localUser("reset.hash@example.com", "old-password-1", true);

        startReset("reset.hash@example.com");

        User after = reload(user);
        assertNotNull(after.getPasswordResetCode(), "a reset should leave a code on the account");
        assertFalse(after.getPasswordResetCode().matches("\\d{6}"),
            "the reset code must not be stored in the clear");
        assertEquals(64, after.getPasswordResetCode().length(),
            "an HMAC-SHA256 digest in hex is 64 characters");
        assertTrue(after.getPasswordResetExpiry().isAfter(LocalDateTime.now()),
            "the code should still be usable");
    }

    /** No password to reset means no code to send, and saying so rather than waiting. */
    @Test
    void anAccountWithNoPasswordIsNotSentACode() throws Exception {
        User social = userRepository.save(User.builder()
            .email("google-only@example.com")
            .provider("GOOGLE")
            .providerId("google-1")
            .emailVerified(true)
            .build());

        startReset("google-only@example.com");

        assertNull(reload(social).getPasswordResetCode(),
            "there is no password here, so there is nothing to issue a code for");

        // And a reset cannot invent one, whatever code is offered.
        submitReset("google-only@example.com", "123456", "new-password-1")
            .andExpect(status().isBadRequest());
    }

    /* ---------------------------------------------------------------- *
     * Spending a code
     * ---------------------------------------------------------------- */

    @Test
    void theWrongCodeChangesNothing() throws Exception {
        User user = localUser("reset.wrong@example.com", "old-password-1", true);
        String code = passwordResetService.issueResetCode(user);
        String otherCode = "000000".equals(code) ? "111111" : "000000";

        submitReset("reset.wrong@example.com", otherCode, "new-password-1")
            .andExpect(status().isBadRequest());

        assertTrue(signIn("reset.wrong@example.com", "old-password-1").path("token").isTextual(),
            "a wrong code must leave the old password working");

        // Reusing the endpoint with the code that was never issued is not enough either.
        submitReset("reset.wrong@example.com", code, "new-password-2")
            .andExpect(status().isOk());
    }

    @Test
    void anExpiredCodeIsRefused() throws Exception {
        User user = localUser("reset.expired@example.com", "old-password-1", true);
        String code = passwordResetService.issueResetCode(user);

        User expired = reload(user);
        expired.setPasswordResetExpiry(LocalDateTime.now().minusMinutes(1));
        userRepository.save(expired);

        submitReset("reset.expired@example.com", code, "new-password-1")
            .andExpect(status().isBadRequest());
    }

    @Test
    void aCodeIsSpentWhenItIsUsed() throws Exception {
        User user = localUser("reset.once@example.com", "old-password-1", true);
        String code = passwordResetService.issueResetCode(user);

        submitReset("reset.once@example.com", code, "new-password-1")
            .andExpect(status().isOk());

        submitReset("reset.once@example.com", code, "third-password-1")
            .andExpect(status().isBadRequest());

        assertTrue(signIn("reset.once@example.com", "new-password-1").path("token").isTextual(),
            "the first reset should be the one that took");
    }

    @Test
    void theNewPasswordMustDifferFromTheOldOne() throws Exception {
        User user = localUser("reset.same@example.com", "old-password-1", true);
        String code = passwordResetService.issueResetCode(user);

        submitReset("reset.same@example.com", code, "old-password-1")
            .andExpect(status().isBadRequest());
    }

    @Test
    void theCodeAndTheAddressMustBothMatch() throws Exception {
        User owner = localUser("reset.two@example.com", "old-password-1", true);
        localUser("reset.other@example.com", "old-password-1", true);
        String code = passwordResetService.issueResetCode(owner);

        // The right code against the wrong account.
        submitReset("reset.other@example.com", code, "new-password-1")
            .andExpect(status().isBadRequest());
    }

    /* ---------------------------------------------------------------- *
     * What the reset is for
     * ---------------------------------------------------------------- */

    @Test
    void resettingChangesThePassword() throws Exception {
        localUser("reset.works@example.com", "old-password-1", true);
        User user = reload("reset.works@example.com");
        String code = passwordResetService.issueResetCode(user);

        submitReset("reset.works@example.com", code, "new-password-1")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token").isNotEmpty())
            .andExpect(jsonPath("$.emailVerified").value(true));

        assertTrue(signIn("reset.works@example.com", "new-password-1").path("token").isTextual(),
            "the chosen password should sign in");
        assertFalse(signIn("reset.works@example.com", "old-password-1").path("token").isTextual(),
            "the old password should not");
    }

    /**
     * The reason to reset a password you think someone else has. Without this the
     * reset would change a password and leave the thief signed in, which is worse
     * than useless: it would read as having fixed something.
     */
    @Test
    void resettingSignsOutEverySessionSignedInBeforeIt() throws Exception {
        User user = localUser("reset.sessions@example.com", "old-password-1", true);
        String tokenFromBefore = jwtService.generateToken(user);

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + tokenFromBefore))
            .andExpect(status().isOk());

        String code = passwordResetService.issueResetCode(reload(user));

        String response = submitReset("reset.sessions@example.com", code, "new-password-1")
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        String tokenFromReset = objectMapper.readTree(response).get("token").asText();

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + tokenFromBefore))
            .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + tokenFromReset))
            .andExpect(status().isOk());
    }

    /**
     * Reading the code out of the mailbox is the same proof the signup code asks
     * for, so someone who never finished signing up can finish here.
     */
    @Test
    void aResetAlsoConfirmsAnAddressThatWasNeverConfirmed() throws Exception {
        localUser("reset.pending@example.com", "old-password-1", false);
        User user = reload("reset.pending@example.com");
        String code = passwordResetService.issueResetCode(user);

        submitReset("reset.pending@example.com", code, "new-password-1")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.emailVerified").value(true));

        assertTrue(reload(user).isEmailVerified(), "the reset should have confirmed the address");
        assertTrue(signIn("reset.pending@example.com", "new-password-1").path("token").isTextual(),
            "and signing in should no longer be held up by verification");
    }

    /* ---------------------------------------------------------------- *
     * Fixtures
     * ---------------------------------------------------------------- */

    private void startReset(String email) throws Exception {
        mockMvc.perform(post("/api/auth/forgot-password")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", email))))
            .andExpect(status().isOk());
    }

    private org.springframework.test.web.servlet.ResultActions submitReset(String email,
                                                                          String code,
                                                                          String newPassword) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("email", email);
        body.put("code", code);
        body.put("newPassword", newPassword);

        return mockMvc.perform(post("/api/auth/reset-password")
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(body)));
    }

    /** The body of a sign-in attempt, so a test can assert what the password does. */
    private JsonNode signIn(String email, String password) throws Exception {
        String response = mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", email, "password", password))))
            .andReturn().getResponse().getContentAsString();

        return objectMapper.readTree(response);
    }

    private User localUser(String email, String password, boolean verified) {
        return userRepository.save(User.builder()
            .email(email)
            .name("Reset Owner")
            .provider("LOCAL")
            .passwordHash(passwordEncoder.encode(password))
            .emailVerified(verified)
            .build());
    }

    private User reload(User user) {
        return reload(user.getEmail());
    }

    private User reload(String email) {
        return userRepository.findByEmailIgnoreCase(email).orElseThrow();
    }

    private String json(Map<String, ?> body) throws Exception {
        return objectMapper.writeValueAsString(new LinkedHashMap<>(body));
    }
}
