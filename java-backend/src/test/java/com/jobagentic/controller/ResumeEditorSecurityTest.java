package com.jobagentic.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.JWTService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Exercises the real security filter chain: the endpoint must be reachable for an
 * authenticated caller and refused for an anonymous one.
 *
 * <p>A token alone is not enough for either. The filter resolves the account the
 * token names and checks that the token belongs to the generation the account
 * currently accepts, so a signature for an account that has since been deleted —
 * or whose password has since changed — gets an anonymous request.
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class ResumeEditorSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JWTService jwtService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ObjectMapper objectMapper;

    private String requestBody() throws Exception {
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

    @Test
    void refusesAnonymousRequests() throws Exception {
        mockMvc.perform(post("/api/edit-resume/auto")
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody()))
            .andExpect(status().is(not(200)));
    }

    @Test
    void allowsAuthenticatedRequests() throws Exception {
        User user = userRepository.save(User.builder()
            .email("editor-owner@example.com")
            .provider("LOCAL")
            .emailVerified(true)
            .build());

        mockMvc.perform(post("/api/edit-resume/auto")
                .header("Authorization", "Bearer " + jwtService.generateToken(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody()))
            .andExpect(status().isOk());
    }

    /**
     * The row is the authority. A token minted for a row that is gone used to
     * authenticate anyway, because the filter only ever read the token.
     */
    @Test
    void refusesATokenForAnAccountThatNoLongerExists() throws Exception {
        User user = userRepository.save(User.builder()
            .email("deleted-editor@example.com")
            .provider("LOCAL")
            .emailVerified(true)
            .build());
        String token = jwtService.generateToken(user);

        userRepository.delete(user);

        mockMvc.perform(post("/api/edit-resume/auto")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody()))
            .andExpect(status().is(not(200)));
    }
}
