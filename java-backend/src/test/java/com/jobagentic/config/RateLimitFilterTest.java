package com.jobagentic.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The limiter is off everywhere else (see application-test.properties) so that
 * unrelated tests cannot exhaust each other's budget. Here it is switched on
 * with a deliberately tiny allowance.
 */
@SpringBootTest(properties = {
    "app.rate-limit.enabled=true",
    "app.rate-limit.auth.requests=3",
    "app.rate-limit.auth.window-seconds=60",
    "app.rate-limit.work.requests=2",
    "app.rate-limit.work.window-seconds=60"
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
class RateLimitFilterTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("a burst of failed logins is cut off with 429")
    void limitsRepeatedLoginAttempts() throws Exception {
        for (int attempt = 0; attempt < 3; attempt++) {
            login("nobody@example.com");
        }

        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("nobody@example.com")))
            .andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("each limited endpoint keeps its own budget")
    void countsEachEndpointSeparately() throws Exception {
        for (int attempt = 0; attempt < 4; attempt++) {
            login("someone-else@example.com");
        }

        // /login is now exhausted for this address, but /verify is untouched.
        mockMvc.perform(post("/api/auth/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                    Map.of("email", "someone-else@example.com", "code", "000000"))))
            .andExpect(status().isBadRequest());
    }

    private void login(String email) throws Exception {
        mockMvc.perform(post("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body(email)));
    }

    private String body(String email) throws Exception {
        return objectMapper.writeValueAsString(Map.of("email", email, "password", "not-the-password"));
    }
}
