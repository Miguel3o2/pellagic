package com.jobagentic.controller;

import com.jobagentic.model.Subscription;
import com.jobagentic.model.User;
import com.jobagentic.repository.StripeWebhookEventRepository;
import com.jobagentic.repository.SubscriptionRepository;
import com.jobagentic.repository.UserRepository;
import com.stripe.Stripe;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The webhook is the only way a Stripe payment becomes an entitlement, so these
 * tests exercise the real signature path rather than calling the service
 * directly. Stripe's HMAC scheme is simple enough to reproduce: sign
 * {@code timestamp + "." + payload} with the webhook secret.
 *
 * <p>No network call is made: signature verification and event deserialization
 * are local, and a test event never creates a Checkout Session.
 */
@SpringBootTest(properties = {
    "app.stripe.secret-key=sk_test_dummy",
    "app.stripe.webhook-secret=whsec_test_secret",
    "app.stripe.starter-monthly-price-id=price_starter_monthly",
    "app.stripe.starter-annual-price-id=price_starter_annual",
    "app.stripe.pro-monthly-price-id=price_pro_monthly",
    "app.stripe.pro-annual-price-id=price_pro_annual"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class StripeWebhookTest {

    private static final String WEBHOOK_SECRET = "whsec_test_secret";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private SubscriptionRepository subscriptionRepository;

    @Autowired
    private StripeWebhookEventRepository webhookEvents;

    @Test
    void checkoutSessionCompletedGrantsThePlan() throws Exception {
        User user = createUser();
        String suffix = UUID.randomUUID().toString();
        String customer = "cus_" + suffix;
        String subscription = "sub_" + suffix;
        String eventId = "evt_checkout_" + suffix;
        String payload = event(eventId, "checkout.session.completed", Instant.now().getEpochSecond(),
            checkoutObject(user, customer, subscription, "PRO"));

        postSigned(payload)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.received").value(true));

        Subscription saved = subscriptionRepository.findByUserId(user.getId()).orElseThrow();
        assertThat(saved.getPlan()).isEqualTo("PRO");
        assertThat(saved.getStatus()).isEqualTo("ACTIVE");
        assertThat(saved.getStripeCustomerId()).isEqualTo(customer);
        assertThat(saved.getStripeSubscriptionId()).isEqualTo(subscription);
        assertThat(webhookEvents.existsByEventId(eventId)).isTrue();
    }

    @Test
    void aDuplicateDeliveryIsAcknowledgedWithoutApplyingItAgain() throws Exception {
        User user = createUser();
        String suffix = UUID.randomUUID().toString();
        String eventId = "evt_duplicate_" + suffix;
        String payload = event(eventId, "checkout.session.completed", Instant.now().getEpochSecond(),
            checkoutObject(user, "cus_" + suffix, "sub_" + suffix, "PRO"));

        postSigned(payload).andExpect(status().isOk());

        // Move the entitlement back by hand. A replayed event must not put the
        // plan back: the idempotency key says this delivery was already seen.
        Subscription subscription = subscriptionRepository.findByUserId(user.getId()).orElseThrow();
        subscription.setPlan("FREE");
        subscriptionRepository.save(subscription);

        postSigned(payload).andExpect(status().isOk());

        assertThat(subscriptionRepository.findByUserId(user.getId()).orElseThrow().getPlan())
            .isEqualTo("FREE");
    }

    @Test
    void aBadSignatureChangesNothing() throws Exception {
        User user = createUser();
        String suffix = UUID.randomUUID().toString();
        String eventId = "evt_bad_signature_" + suffix;
        String payload = event(eventId, "checkout.session.completed", Instant.now().getEpochSecond(),
            checkoutObject(user, "cus_" + suffix, "sub_" + suffix, "PRO"));

        mockMvc.perform(post("/api/billing/webhook")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Stripe-Signature", "t=" + Instant.now().getEpochSecond() + ",v1=deadbeef")
                .content(payload))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("Invalid Stripe signature"));

        assertThat(subscriptionRepository.findByUserId(user.getId())).isEmpty();
        assertThat(webhookEvents.existsByEventId(eventId)).isFalse();
    }

    @Test
    void anOlderCancellationCannotUndoANewerRenewal() throws Exception {
        User user = createUser();
        String suffix = UUID.randomUUID().toString();
        String customer = "cus_" + suffix;
        String subscriptionId = "sub_" + suffix;
        subscriptionRepository.save(Subscription.builder()
            .userId(user.getId())
            .plan("PRO")
            .status("ACTIVE")
            .automationEnabled(true)
            .requireApproval(false)
            .stripeCustomerId(customer)
            .stripeSubscriptionId(subscriptionId)
            .build());

        long now = Instant.now().getEpochSecond();
        String renewal = event("evt_renewal_" + suffix, "customer.subscription.updated", now,
            subscriptionObject(user, customer, subscriptionId, "active", "PRO"));
        postSigned(renewal).andExpect(status().isOk());

        // Stripe can deliver an older cancellation after the renewal. Applying
        // it would end a subscription that is still live.
        String staleCancellation = event("evt_stale_cancel_" + suffix,
            "customer.subscription.deleted", now - 3600,
            subscriptionObject(user, customer, subscriptionId, "canceled", "PRO"));
        postSigned(staleCancellation).andExpect(status().isOk());

        Subscription saved = subscriptionRepository.findByUserId(user.getId()).orElseThrow();
        assertThat(saved.getPlan()).isEqualTo("PRO");
        assertThat(saved.getStatus()).isEqualTo("ACTIVE");
        assertThat(saved.getStripeSubscriptionId()).isEqualTo(subscriptionId);
        assertThat(saved.isAutomationEnabled()).isTrue();
    }

    @Test
    void aNewerCancellationStillEndsTheSubscription() throws Exception {
        User user = createUser();
        String suffix = UUID.randomUUID().toString();
        String customer = "cus_" + suffix;
        String subscriptionId = "sub_" + suffix;
        subscriptionRepository.save(Subscription.builder()
            .userId(user.getId())
            .plan("PRO")
            .status("ACTIVE")
            .automationEnabled(true)
            .requireApproval(false)
            .stripeCustomerId(customer)
            .stripeSubscriptionId(subscriptionId)
            .build());

        long now = Instant.now().getEpochSecond();
        postSigned(event("evt_start_" + suffix, "customer.subscription.updated", now - 100,
            subscriptionObject(user, customer, subscriptionId, "active", "PRO")))
            .andExpect(status().isOk());
        postSigned(event("evt_cancel_" + suffix, "customer.subscription.deleted", now,
            subscriptionObject(user, customer, subscriptionId, "canceled", "PRO")))
            .andExpect(status().isOk());

        Subscription saved = subscriptionRepository.findByUserId(user.getId()).orElseThrow();
        assertThat(saved.getPlan()).isEqualTo("FREE");
        assertThat(saved.getStripeSubscriptionId()).isNull();
        assertThat(saved.isAutomationEnabled()).isFalse();
    }

    @Test
    void aCancellationAtPeriodEndIsVisibleBeforeTheSubscriptionEnds() throws Exception {
        User user = createUser();
        String suffix = UUID.randomUUID().toString();
        String customer = "cus_" + suffix;
        String subscriptionId = "sub_" + suffix;
        subscriptionRepository.save(Subscription.builder()
            .userId(user.getId())
            .plan("PRO")
            .status("ACTIVE")
            .automationEnabled(true)
            .requireApproval(true)
            .stripeCustomerId(customer)
            .stripeSubscriptionId(subscriptionId)
            .build());

        long now = Instant.now().getEpochSecond();
        long periodEnd = now + 30L * 24 * 3600;
        postSigned(event("evt_cancel_scheduled_" + suffix, "customer.subscription.updated", now,
            subscriptionObject(user, customer, subscriptionId, "active", "PRO", true, periodEnd)))
            .andExpect(status().isOk());

        Subscription saved = subscriptionRepository.findByUserId(user.getId()).orElseThrow();
        assertThat(saved.getPlan()).isEqualTo("PRO");
        assertThat(saved.getStatus()).isEqualTo("ACTIVE");
        assertThat(saved.isCancelAtPeriodEnd()).isTrue();
        assertThat(saved.getBillingPeriodEnd()).isNotNull();

        // A customer who resumes the subscription before the period ends must
        // see the cancellation flag clear; the plan never changed.
        postSigned(event("evt_cancel_cleared_" + suffix, "customer.subscription.updated", now + 1,
            subscriptionObject(user, customer, subscriptionId, "active", "PRO", false, periodEnd)))
            .andExpect(status().isOk());

        Subscription resumed = subscriptionRepository.findByUserId(user.getId()).orElseThrow();
        assertThat(resumed.getPlan()).isEqualTo("PRO");
        assertThat(resumed.isCancelAtPeriodEnd()).isFalse();
    }

    private org.springframework.test.web.servlet.ResultActions postSigned(String payload)
        throws Exception {
        return mockMvc.perform(post("/api/billing/webhook")
            .contentType(MediaType.APPLICATION_JSON)
            .header("Stripe-Signature", signature(payload))
            .content(payload));
    }

    private String signature(String payload) throws Exception {
        long timestamp = Instant.now().getEpochSecond();
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] hash = mac.doFinal(
            (timestamp + "." + payload).getBytes(StandardCharsets.UTF_8));
        return "t=" + timestamp + ",v1=" + HexFormat.of().formatHex(hash);
    }

    private String event(String id, String type, long created, String object) {
        return """
            {"id":"%s","object":"event","api_version":"%s","type":"%s","created":%d,
             "data":{"object":%s}}
            """.formatted(id, Stripe.API_VERSION, type, created, object);
    }

    private String checkoutObject(User user, String customer, String subscription, String plan) {
        return """
            {"id":"cs_%d","object":"checkout.session","customer":"%s","subscription":"%s",
             "client_reference_id":"%d","metadata":{"user_id":"%d","plan":"%s"}}
            """.formatted(user.getId(), customer, subscription, user.getId(), user.getId(), plan);
    }

    private String subscriptionObject(User user, String customer, String subscription,
                                      String status, String plan) {
        return subscriptionObject(user, customer, subscription, status, plan, false, 0L);
    }

    private String subscriptionObject(User user, String customer, String subscription,
                                      String status, String plan, boolean cancelAtPeriodEnd,
                                      long currentPeriodEnd) {
        String items = currentPeriodEnd > 0
            ? ",\"items\":{\"data\":[{\"current_period_end\":" + currentPeriodEnd + "}]}"
            : "";
        return """
            {"id":"%s","object":"subscription","customer":"%s","status":"%s",
             "cancel_at_period_end":%s,
             "metadata":{"user_id":"%d","plan":"%s"}%s}
            """.formatted(subscription, customer, status, cancelAtPeriodEnd,
                user.getId(), plan, items);
    }

    private User createUser() {
        String email = "stripe-" + UUID.randomUUID() + "@example.com";
        return userRepository.save(User.builder()
            .email(email)
            .name("Stripe Test")
            .provider("LOCAL")
            .emailVerified(true)
            .build());
    }
}
