package com.jobagentic.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.model.Resume;
import com.jobagentic.model.TrackedJob;
import com.jobagentic.model.User;
import com.jobagentic.repository.ResumeRepository;
import com.jobagentic.repository.TrackedJobRepository;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.JWTService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The account API: read, rename, re-password and delete. Every route is
 * authenticated, so the tests drive it with real JWTs minted for real rows.
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class AccountControllerTest {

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
    private ResumeRepository resumeRepository;

    @Autowired
    private TrackedJobRepository trackedJobRepository;

    @Test
    void exportRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/auth/account/export"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void exportContainsOnlyTheCallersDataAndNoSecrets() throws Exception {
        User owner = createLocalUser("export.owner@example.com", "password-1234");
        User other = createLocalUser("export.other@example.com", "password-1234");

        resumeRepository.save(Resume.builder()
            .userId(owner.getId())
            .name("owner.txt")
            .content("Owner resume text")
            .contentHash("a".repeat(64))
            .build());
        resumeRepository.save(Resume.builder()
            .userId(other.getId())
            .name("other.txt")
            .content("Other account resume")
            .contentHash("b".repeat(64))
            .build());
        trackedJobRepository.save(TrackedJob.builder()
            .userId(owner.getId())
            .jobTitle("Owner role")
            .company("Owner Co")
            .status("SAVED")
            .build());

        String body = mockMvc.perform(get("/api/auth/account/export")
                .header("Authorization", bearer(owner)))
            .andExpect(status().isOk())
            .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("attachment")))
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
            .andExpect(jsonPath("$.account.email").value("export.owner@example.com"))
            .andExpect(jsonPath("$.resumes.length()").value(1))
            .andExpect(jsonPath("$.resumes[0].content").value("Owner resume text"))
            .andExpect(jsonPath("$.trackedJobs[0].jobTitle").value("Owner role"))
            .andExpect(jsonPath("$.account.passwordHash").doesNotExist())
            .andExpect(jsonPath("$.account.verificationCode").doesNotExist())
            .andExpect(jsonPath("$.account.passwordResetCode").doesNotExist())
            .andReturn().getResponse().getContentAsString();

        assertFalse(body.contains("Other account resume"),
            "the export must not contain another account's resume");
        assertFalse(body.contains("export.other@example.com"),
            "the export must not contain another account's email");
    }

    @Test
    void meRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void meReturnsTheSignedInProfileWithoutSecrets() throws Exception {
        User user = createLocalUser("acct.me@example.com", "password-1234");

        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer(user)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.email").value("acct.me@example.com"))
            .andExpect(jsonPath("$.name").value("Account Owner"))
            .andExpect(jsonPath("$.emailVerified").value(true))
            .andExpect(jsonPath("$.provider").value("LOCAL"))
            .andExpect(jsonPath("$.passwordLogin").value(true))
            .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void updateProfileRenamesTheAccount() throws Exception {
        User user = createLocalUser("acct.rename@example.com", "password-1234");

        mockMvc.perform(put("/api/auth/profile")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", "  Priya Raman  "))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.name").value("Priya Raman"));

        assertEquals("Priya Raman",
            userRepository.findByEmailIgnoreCase("acct.rename@example.com").orElseThrow().getName());
    }

    @Test
    void updateProfileRejectsABlankName() throws Exception {
        User user = createLocalUser("acct.blank@example.com", "password-1234");

        mockMvc.perform(put("/api/auth/profile")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", "   "))))
            .andExpect(status().isBadRequest());
    }

    /** Renaming must not look like a fresh sign-in on the account page. */
    @Test
    void updateProfileDoesNotTouchLastLogin() throws Exception {
        User user = createLocalUser("acct.lastlogin@example.com", "password-1234");
        LocalDateTime stored = userRepository.findByEmailIgnoreCase("acct.lastlogin@example.com")
            .orElseThrow().getLastLoginAt();

        mockMvc.perform(put("/api/auth/profile")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", "Renamed"))))
            .andExpect(status().isOk());

        assertEquals(stored,
            userRepository.findByEmailIgnoreCase("acct.lastlogin@example.com").orElseThrow().getLastLoginAt());
    }

    @Test
    void changePasswordReplacesTheHash() throws Exception {
        User user = createLocalUser("acct.password@example.com", "password-1234");

        mockMvc.perform(post("/api/auth/password")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("currentPassword", "password-1234", "newPassword", "replacement-99"))))
            .andExpect(status().isOk());

        String hash = userRepository.findByEmailIgnoreCase("acct.password@example.com")
            .orElseThrow().getPasswordHash();
        assertTrue(passwordEncoder.matches("replacement-99", hash));
        assertFalse(passwordEncoder.matches("password-1234", hash));
    }

    /**
     * A password change retires the token it was made with, so the response has to
     * carry a replacement. Without one, changing your own password would sign you
     * out of the browser you changed it from.
     */
    @Test
    void changePasswordHandsBackATokenAndRetiresTheOldOne() throws Exception {
        User user = createLocalUser("acct.sessions@example.com", "password-1234");
        String tokenFromBefore = jwtService.generateToken(user);

        String response = mockMvc.perform(post("/api/auth/password")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("currentPassword", "password-1234", "newPassword", "replacement-99"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token").isNotEmpty())
            .andReturn().getResponse().getContentAsString();

        String tokenFromChange = objectMapper.readTree(response).get("token").asText();

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + tokenFromBefore))
            .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + tokenFromChange))
            .andExpect(status().isOk());
    }

    @Test
    void changePasswordRejectsTheWrongCurrentPassword() throws Exception {
        User user = createLocalUser("acct.wrongcurrent@example.com", "password-1234");

        mockMvc.perform(post("/api/auth/password")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("currentPassword", "not-my-password", "newPassword", "replacement-99"))))
            .andExpect(status().isBadRequest());

        String hash = userRepository.findByEmailIgnoreCase("acct.wrongcurrent@example.com")
            .orElseThrow().getPasswordHash();
        assertTrue(passwordEncoder.matches("password-1234", hash), "the stored password must survive a rejected change");
    }

    @Test
    void changePasswordRejectsAReusedPassword() throws Exception {
        User user = createLocalUser("acct.reuse@example.com", "password-1234");

        mockMvc.perform(post("/api/auth/password")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("currentPassword", "password-1234", "newPassword", "password-1234"))))
            .andExpect(status().isBadRequest());
    }

    @Test
    void changePasswordIsUnavailableForOAuthAccounts() throws Exception {
        User user = createOAuthUser("acct.oauth@example.com", "GOOGLE");

        mockMvc.perform(post("/api/auth/password")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("currentPassword", "anything-at-all", "newPassword", "replacement-99"))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message", containsString("Google")));
    }

    @Test
    void deleteAccountNeedsTheEmailTypedBack() throws Exception {
        User user = createLocalUser("acct.delete.mismatch@example.com", "password-1234");

        mockMvc.perform(delete("/api/auth/account")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", "somebody.else@example.com", "password", "password-1234"))))
            .andExpect(status().isBadRequest());

        assertTrue(userRepository.findByEmailIgnoreCase("acct.delete.mismatch@example.com").isPresent(),
            "a mismatched confirmation must not delete the account");
    }

    @Test
    void deleteAccountNeedsThePassword() throws Exception {
        User user = createLocalUser("acct.delete.nopassword@example.com", "password-1234");

        mockMvc.perform(delete("/api/auth/account")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", "acct.delete.nopassword@example.com"))))
            .andExpect(status().isBadRequest());

        mockMvc.perform(delete("/api/auth/account")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", "acct.delete.nopassword@example.com", "password", "wrong-one"))))
            .andExpect(status().isBadRequest());

        assertTrue(userRepository.findByEmailIgnoreCase("acct.delete.nopassword@example.com").isPresent());
    }

    @Test
    void deleteAccountRemovesTheRow() throws Exception {
        User user = createLocalUser("acct.delete@example.com", "password-1234");

        mockMvc.perform(delete("/api/auth/account")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", "ACCT.DELETE@example.com", "password", "password-1234"))))
            .andExpect(status().isOk());

        assertTrue(userRepository.findByEmailIgnoreCase("acct.delete@example.com").isEmpty());
    }

    /** An OAuth account has no password, so the typed email is the confirmation. */
    @Test
    void deleteAccountWorksForAnOAuthAccount() throws Exception {
        User user = createOAuthUser("acct.delete.oauth@example.com", "GITHUB");

        mockMvc.perform(delete("/api/auth/account")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", "acct.delete.oauth@example.com"))))
            .andExpect(status().isOk());

        assertTrue(userRepository.findByEmailIgnoreCase("acct.delete.oauth@example.com").isEmpty());
    }

    private User createLocalUser(String email, String password) {
        return userRepository.save(User.builder()
            .email(email)
            .name("Account Owner")
            .provider("LOCAL")
            .passwordHash(passwordEncoder.encode(password))
            .emailVerified(true)
            .build());
    }

    private User createOAuthUser(String email, String provider) {
        return userRepository.save(User.builder()
            .email(email)
            .name("Social Owner")
            .provider(provider)
            .providerId(provider.toLowerCase() + "-" + email)
            .emailVerified(true)
            .build());
    }

    private String bearer(User user) {
        return "Bearer " + jwtService.generateToken(user);
    }

    private String json(Map<String, ?> body) throws Exception {
        return objectMapper.writeValueAsString(new LinkedHashMap<>(body));
    }
}
