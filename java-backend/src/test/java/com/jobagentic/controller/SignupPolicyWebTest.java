package com.jobagentic.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The signup rules, driven through the real endpoint: only the allowed domains
 * get in, and one mailbox cannot hold two accounts however it is spelled.
 *
 * <p>The DNS check is switched off here because it needs no network to be
 * meaningful; EmailPolicyTest covers that rule directly.
 */
@SpringBootTest(properties = {
    "app.signup.allowed-domains=gmail.com,googlemail.com",
    "app.signup.verify-domain-has-mx=false"
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
class SignupPolicyWebTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("an address outside the allowed domains is refused, with the reason shown")
    void refusesDomainsOutsideTheAllowList() throws Exception {
        mockMvc.perform(register("Outsider", "outsider@example.com", "password123"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(containsString("Gmail")));
    }

    @Test
    @DisplayName("a second spelling of the same Gmail mailbox is refused as a duplicate")
    void refusesASecondSpellingOfOneMailbox() throws Exception {
        mockMvc.perform(register("First", "dot.ted+news@gmail.com", "password123"))
            .andExpect(status().isOk());

        mockMvc.perform(register("Second", "dotted@gmail.com", "password123"))
            .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("any spelling of the mailbox signs in to the one account")
    void anySpellingSignsIn() throws Exception {
        mockMvc.perform(register("Signer", "signer.one@gmail.com", "password123"))
            .andExpect(status().isOk());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("email", "signerone@googlemail.com");
        body.put("password", "password123");

        // Found at all proves the lookup ran on the mailbox rather than the text:
        // a different account would be a 401.
        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.requiresVerification").value(true));
    }

    @Test
    @DisplayName("the allowed domains are published, so the form can state them up front")
    void publishesTheAllowedDomains() throws Exception {
        mockMvc.perform(get("/api/config"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.signupDomains[0]").value("gmail.com"));
    }

    private MockHttpServletRequestBuilder register(String name, String email, String password)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("email", email);
        body.put("password", password);
        body.put("termsVersion", "test-terms-v1");
        body.put("acceptedTerms", true);

        return post("/api/auth/register")
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(body));
    }
}
