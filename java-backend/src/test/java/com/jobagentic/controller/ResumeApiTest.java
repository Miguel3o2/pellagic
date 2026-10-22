package com.jobagentic.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.model.User;
import com.jobagentic.repository.ResumeRepository;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.JWTService;
import com.jobagentic.service.ResumeService;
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
import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The resume on the account: versions, exact text, ownership, and the one
 * property the whole log rests on — saving unchanged text does not invent a
 * version.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ResumeApiTest {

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
    private ResumeRepository resumeRepository;

    @Autowired
    private JWTService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void savingAResumeMakesItTheCurrentVersion() throws Exception {
        User user = createLocalUser("resume-save@example.com");

        save(bearer(user), "priya.txt", RESUME)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").isNumber())
            .andExpect(jsonPath("$.contentHash").isNotEmpty())
            .andExpect(jsonPath("$.content").value(RESUME));

        mockMvc.perform(get("/api/resumes").header("Authorization", bearer(user)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].current").value(true))
            .andExpect(jsonPath("$[0].name").value("priya.txt"))
            .andExpect(jsonPath("$[0].characters").value(RESUME.codePointCount(0, RESUME.length())));
    }

    @Test
    void theTextRoundTripsByteForByte() throws Exception {
        User user = createLocalUser("resume-exact@example.com");
        String text = "line one\r\n\tindented — em dash\r\n\r\nlast line without newline";

        long id = saveAndGetId(bearer(user), text);

        mockMvc.perform(get("/api/resumes/" + id).header("Authorization", bearer(user)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content").value(text));
    }

    @Test
    void savingUnchangedTextDoesNotAddAVersion() throws Exception {
        User user = createLocalUser("resume-dedupe@example.com");

        long first = saveAndGetId(bearer(user), RESUME);
        long second = saveAndGetId(bearer(user), RESUME);

        assertEquals(first, second);
        mockMvc.perform(get("/api/resumes").header("Authorization", bearer(user)))
            .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void anEditBecomesTheNewCurrentVersion() throws Exception {
        User user = createLocalUser("resume-edit@example.com");
        String bearer = bearer(user);

        long oldId = saveAndGetId(bearer, RESUME);
        long newId = saveAndGetId(bearer, RESUME.replace("6.4%", "7.1%"));

        assertNotEquals(oldId, newId);
        mockMvc.perform(get("/api/resumes").header("Authorization", bearer))
            .andExpect(jsonPath("$", hasSize(2)))
            .andExpect(jsonPath("$[0].id").value(newId))
            .andExpect(jsonPath("$[0].current").value(true))
            .andExpect(jsonPath("$[1].id").value(oldId))
            .andExpect(jsonPath("$[1].current").value(false));
    }

    @Test
    void deletingTheCurrentVersionPromotesThePrevious() throws Exception {
        User user = createLocalUser("resume-delete-current@example.com");
        String bearer = bearer(user);

        long oldId = saveAndGetId(bearer, RESUME);
        long newId = saveAndGetId(bearer, RESUME.replace("6.4%", "7.1%"));

        mockMvc.perform(delete("/api/resumes/" + newId).header("Authorization", bearer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.message").value("Resume removed."));

        mockMvc.perform(get("/api/resumes").header("Authorization", bearer))
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].id").value(oldId))
            .andExpect(jsonPath("$[0].current").value(true));
    }

    @Test
    void anotherAccountCanNeitherReadNorDeleteIt() throws Exception {
        User owner = createLocalUser("resume-owner@example.com");
        User stranger = createLocalUser("resume-stranger@example.com");

        long id = saveAndGetId(bearer(owner), RESUME);

        mockMvc.perform(get("/api/resumes/" + id).header("Authorization", bearer(stranger)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.message").value("No resume " + id + " belongs to this account."));

        mockMvc.perform(delete("/api/resumes/" + id).header("Authorization", bearer(stranger)))
            .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/resumes").header("Authorization", bearer(stranger)))
            .andExpect(jsonPath("$", hasSize(0)));

        // The refused delete must not have removed the owner's row.
        mockMvc.perform(get("/api/resumes/" + id).header("Authorization", bearer(owner)))
            .andExpect(status().isOk());
    }

    @Test
    void blankTextIsRejected() throws Exception {
        User user = createLocalUser("resume-blank@example.com");

        save(bearer(user), "empty.txt", "   \n\t ")
            .andExpect(status().isBadRequest());
    }

    @Test
    void oversizedTextIsRejected() throws Exception {
        User user = createLocalUser("resume-oversized@example.com");

        save(bearer(user), "big.txt", "a".repeat(100_001))
            .andExpect(status().isBadRequest());
    }

    @Test
    void unauthenticatedRequestsAreRefusedByTheSecurityChain() throws Exception {
        mockMvc.perform(get("/api/resumes"))
            .andExpect(status().isUnauthorized())
            // The chain's message, not the controller's: proving the route is in
            // SECURED_ENDPOINTS and not merely guarded by its own code.
            .andExpect(jsonPath("$.message").value("Authentication required"));
    }

    @Test
    void deletingTheAccountRemovesItsResumes() throws Exception {
        User user = createLocalUser("resume-cascade@example.com");
        long id = saveAndGetId(bearer(user), RESUME);

        userRepository.delete(user);
        userRepository.flush();

        assertFalse(resumeRepository.findById(id).isPresent());
    }

    @Test
    void onlyTheNewestTwentyVersionsAreKept() throws Exception {
        User user = createLocalUser("resume-retention@example.com");
        String bearer = bearer(user);

        long oldest = saveAndGetId(bearer, RESUME);
        for (int i = 0; i < ResumeService.MAX_VERSIONS; i++) {
            saveAndGetId(bearer, RESUME + "\nRevision " + i);
        }

        mockMvc.perform(get("/api/resumes").header("Authorization", bearer))
            .andExpect(jsonPath("$", hasSize(ResumeService.MAX_VERSIONS)));

        mockMvc.perform(get("/api/resumes/" + oldest).header("Authorization", bearer))
            .andExpect(status().isNotFound());
    }

    private ResultActions save(String bearer, String name, String content) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        if (name != null) {
            body.put("name", name);
        }
        body.put("content", content);

        return mockMvc.perform(post("/api/resumes")
            .header("Authorization", bearer)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(body)));
    }

    private long saveAndGetId(String bearer, String content) throws Exception {
        String response = save(bearer, "resume.txt", content)
            .andExpect(status().is2xxSuccessful())
            .andReturn().getResponse().getContentAsString();

        JsonNode saved = objectMapper.readTree(response);
        assertNotNull(saved.get("id"));
        return saved.get("id").asLong();
    }

    private User createLocalUser(String email) {
        return userRepository.save(User.builder()
            .email(email)
            .name("Resume Owner")
            .provider("LOCAL")
            .passwordHash(passwordEncoder.encode("password-1234"))
            .emailVerified(true)
            .build());
    }

    private String bearer(User user) {
        return "Bearer " + jwtService.generateToken(user);
    }
}
