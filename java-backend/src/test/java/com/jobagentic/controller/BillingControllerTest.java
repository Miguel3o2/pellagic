package com.jobagentic.controller;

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

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Billing must be inert until the deployment supplies every Stripe value.
 *
 * <p>This context has no Stripe keys, so it is the "pricing page says billing is
 * not connected" case. The webhook is public at the HTTP layer (Stripe cannot
 * carry a Pelagic JWT) but still refuses to process an event when the webhook
 * secret is absent.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BillingControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JWTService jwtService;

    @Test
    void checkoutRequiresAnAccount() throws Exception {
        mockMvc.perform(post("/api/billing/checkout")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"plan\":\"STARTER\",\"period\":\"monthly\"}"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void checkoutIsUnavailableUntilStripeIsConfigured() throws Exception {
        User user = createUser();

        mockMvc.perform(post("/api/billing/checkout")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"plan\":\"STARTER\",\"period\":\"monthly\"}"))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.error").value("Billing unavailable"));
    }

    @Test
    void portalIsUnavailableUntilStripeIsConfigured() throws Exception {
        User user = createUser();

        mockMvc.perform(post("/api/billing/portal")
                .header("Authorization", bearer(user)))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.error").value("Billing unavailable"));
    }

    @Test
    void cancellationRequiresAnAccount() throws Exception {
        mockMvc.perform(post("/api/billing/cancel"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void cancellationIsUnavailableUntilStripeIsConfigured() throws Exception {
        User user = createUser();

        mockMvc.perform(post("/api/billing/cancel")
                .header("Authorization", bearer(user)))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.error").value("Billing unavailable"));
    }

    @Test
    void webhookIsPublicButInertWithoutAWebhookSecret() throws Exception {
        mockMvc.perform(post("/api/billing/webhook")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.error").value("Billing unavailable"));
    }

    private User createUser() {
        String email = "billing-" + UUID.randomUUID() + "@example.com";
        return userRepository.save(User.builder()
            .email(email)
            .name("Billing Test")
            .provider("LOCAL")
            .passwordHash(passwordEncoder.encode("password-1234"))
            .emailVerified(true)
            .build());
    }

    private String bearer(User user) {
        return "Bearer " + jwtService.generateToken(user);
    }
}
