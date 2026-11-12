package com.jobagentic.controller;

import com.jobagentic.dto.ErrorResponse;
import com.jobagentic.model.SubscriptionPlan;
import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.StripeBillingService;
import com.jobagentic.service.SubscriptionService;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Billing is a server-side redirect flow, not a card form in this app. The
 * browser asks for a Checkout or Portal URL, then leaves for Stripe.
 *
 * <p>The webhook is public at the HTTP layer because Stripe cannot carry a
 * Pelagic JWT. Its authentication is the signature over the raw body, checked
 * against the webhook secret before any entitlement changes.
 */
@RestController
@RequestMapping("/api/billing")
public class BillingController {

    private static final Logger log = LoggerFactory.getLogger(BillingController.class);

    private final StripeBillingService billing;
    private final SubscriptionService subscriptions;
    private final UserRepository userRepository;

    public BillingController(StripeBillingService billing,
                             SubscriptionService subscriptions,
                             UserRepository userRepository) {
        this.billing = billing;
        this.subscriptions = subscriptions;
        this.userRepository = userRepository;
    }

    @PostMapping("/checkout")
    public ResponseEntity<?> checkout(Authentication authentication,
                                      @Valid @RequestBody CheckoutRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }

        SubscriptionPlan plan = SubscriptionPlan.parse(request.plan()).orElse(null);
        if (plan == null || plan == SubscriptionPlan.FREE) {
            return badRequest("Choose Starter or Pro.");
        }
        if (!billing.isConfigured()) {
            return unavailable();
        }
        if (subscriptions.stripeSubscriptionId(user.getId()).isPresent()) {
            return conflict("Subscription already exists",
                "This account already has a subscription. Use the billing portal to change or cancel it.");
        }

        String period = "annual".equalsIgnoreCase(request.period().trim()) ? "annual" : "monthly";
        String customerId = subscriptions.stripeCustomerId(user.getId()).orElse(null);

        try {
            String url = billing.checkoutUrl(user, plan, period, customerId);
            return ResponseEntity.ok(Map.of("url", url));
        } catch (StripeException e) {
            log.warn("Stripe checkout failed for user {}: {}", user.getId(), e.getMessage());
            return upstreamFailure("Stripe could not start checkout. Try again in a moment.");
        } catch (IllegalStateException e) {
            return unavailable();
        }
    }

    @PostMapping("/portal")
    public ResponseEntity<?> portal(Authentication authentication) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        if (!billing.isConfigured()) {
            return unavailable();
        }

        String customerId = subscriptions.stripeCustomerId(user.getId()).orElse(null);
        if (customerId == null) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(ErrorResponse.builder()
                .error("No billing account")
                .message("This account has not completed a checkout yet.")
                .status(HttpStatus.CONFLICT.value())
                .build());
        }

        try {
            return ResponseEntity.ok(Map.of("url", billing.portalUrl(customerId)));
        } catch (StripeException e) {
            log.warn("Stripe portal failed for user {}: {}", user.getId(), e.getMessage());
            return upstreamFailure("Stripe could not open the billing portal. Try again in a moment.");
        } catch (IllegalStateException e) {
            return unavailable();
        }
    }

    /**
     * Cancels in-app, at the end of the paid period. The customer keeps what
     * they paid for and Stripe stops the next charge. This exists so the
     * cancellation promise is a button, not a support email or a hunt through
     * the portal.
     */
    @PostMapping("/cancel")
    public ResponseEntity<?> cancel(Authentication authentication) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        if (!billing.isConfigured()) {
            return unavailable();
        }

        String subscriptionId = subscriptions.stripeSubscriptionId(user.getId()).orElse(null);
        if (subscriptionId == null) {
            return conflict("No Stripe subscription",
                "This account has no live Stripe subscription to cancel.");
        }

        try {
            java.time.LocalDateTime periodEnd = billing.cancelAtPeriodEnd(subscriptionId);
            return ResponseEntity.ok(subscriptions.markCancellationScheduled(user.getId(), periodEnd));
        } catch (StripeException e) {
            log.warn("Stripe cancellation failed for user {}: {}", user.getId(), e.getMessage());
            return upstreamFailure("Stripe could not schedule the cancellation. Try again in a moment.");
        } catch (IllegalStateException e) {
            return unavailable();
        }
    }

    /**
     * The raw body is the signature input. Do not parse or normalize it before
     * verification: a JSON round trip can change the bytes and invalidate an
     * otherwise genuine event.
     */
    @PostMapping("/webhook")
    public ResponseEntity<?> webhook(@RequestBody String payload,
                                     @RequestHeader(value = "Stripe-Signature", required = false) String signature) {
        try {
            billing.handleWebhook(payload, signature);
            return ResponseEntity.ok(Map.of("received", true));
        } catch (SignatureVerificationException | IllegalArgumentException e) {
            log.warn("Rejected Stripe webhook: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid Stripe signature"));
        } catch (IllegalStateException e) {
            return unavailable();
        } catch (RuntimeException e) {
            log.error("Stripe webhook failed", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", "Webhook processing failed"));
        }
    }

    private User currentUser(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            return null;
        }
        return userRepository.findByEmailIgnoreCase(authentication.getName()).orElse(null);
    }

    private ResponseEntity<ErrorResponse> sessionGone() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ErrorResponse.builder()
            .error("Unauthorized")
            .message("This account no longer exists.")
            .status(HttpStatus.UNAUTHORIZED.value())
            .build());
    }

    private ResponseEntity<ErrorResponse> badRequest(String message) {
        return ResponseEntity.badRequest().body(ErrorResponse.builder()
            .error("Invalid request")
            .message(message)
            .status(HttpStatus.BAD_REQUEST.value())
            .build());
    }

    private ResponseEntity<ErrorResponse> conflict(String error, String message) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ErrorResponse.builder()
            .error(error)
            .message(message)
            .status(HttpStatus.CONFLICT.value())
            .build());
    }

    private ResponseEntity<ErrorResponse> unavailable() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(ErrorResponse.builder()
            .error("Billing unavailable")
            .message("Billing is not connected on this server.")
            .status(HttpStatus.SERVICE_UNAVAILABLE.value())
            .build());
    }

    private ResponseEntity<ErrorResponse> upstreamFailure(String message) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(ErrorResponse.builder()
            .error("Billing provider error")
            .message(message)
            .status(HttpStatus.BAD_GATEWAY.value())
            .build());
    }

    public record CheckoutRequest(@NotBlank String plan, @NotBlank String period) {
    }
}
