package com.jobagentic.service;

import com.jobagentic.model.StripeWebhookEvent;
import com.jobagentic.model.SubscriptionPlan;
import com.jobagentic.model.SubscriptionStatus;
import com.jobagentic.model.User;
import com.jobagentic.repository.StripeWebhookEventRepository;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.util.Timestamps;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Event;
import com.stripe.model.StripeObject;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.net.Webhook;
import com.stripe.param.SubscriptionUpdateParams;
import com.stripe.param.checkout.SessionCreateParams;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;

/**
 * Stripe Checkout and the signed webhook that keeps the entitlement in step.
 *
 * <p>The server creates the Checkout Session, so the price id and the plan are
 * chosen here rather than in the browser. The session and the resulting
 * subscription both carry the account id and plan in metadata; the webhook uses
 * that metadata instead of trusting an arbitrary event payload to name a plan.
 *
 * <p>Nothing is chargeable until the secret key, webhook secret and all four
 * price ids are present. That is deliberate: a half-configured deployment should
 * show "billing not connected", not a checkout that fails after the customer has
 * typed a card.
 */
@Service
public class StripeBillingService {

    private static final Logger log = LoggerFactory.getLogger(StripeBillingService.class);

    private final SubscriptionService subscriptionService;
    private final UserRepository userRepository;
    private final StripeWebhookEventRepository webhookEvents;
    private final String secretKey;
    private final String webhookSecret;
    private final String starterMonthlyPriceId;
    private final String starterAnnualPriceId;
    private final String proMonthlyPriceId;
    private final String proAnnualPriceId;
    private final String frontendUrl;

    public StripeBillingService(SubscriptionService subscriptionService,
                                UserRepository userRepository,
                                StripeWebhookEventRepository webhookEvents,
                                @Value("${app.stripe.secret-key:}") String secretKey,
                                @Value("${app.stripe.webhook-secret:}") String webhookSecret,
                                @Value("${app.stripe.starter-monthly-price-id:}") String starterMonthlyPriceId,
                                @Value("${app.stripe.starter-annual-price-id:}") String starterAnnualPriceId,
                                @Value("${app.stripe.pro-monthly-price-id:}") String proMonthlyPriceId,
                                @Value("${app.stripe.pro-annual-price-id:}") String proAnnualPriceId,
                                @Value("${app.frontend-url}") String frontendUrl) {
        this.subscriptionService = subscriptionService;
        this.userRepository = userRepository;
        this.webhookEvents = webhookEvents;
        this.secretKey = trim(secretKey);
        this.webhookSecret = trim(webhookSecret);
        this.starterMonthlyPriceId = trim(starterMonthlyPriceId);
        this.starterAnnualPriceId = trim(starterAnnualPriceId);
        this.proMonthlyPriceId = trim(proMonthlyPriceId);
        this.proAnnualPriceId = trim(proAnnualPriceId);
        this.frontendUrl = trim(frontendUrl).replaceAll("/+$", "");
    }

    public boolean isConfigured() {
        return notBlank(secretKey)
            && notBlank(webhookSecret)
            && notBlank(starterMonthlyPriceId)
            && notBlank(starterAnnualPriceId)
            && notBlank(proMonthlyPriceId)
            && notBlank(proAnnualPriceId);
    }

    /** The URL Stripe Checkout should send the browser to. */
    public String checkoutUrl(User user, SubscriptionPlan plan, String period,
                              String existingCustomerId) throws StripeException {
        requireConfigured();
        if (plan == null || plan == SubscriptionPlan.FREE) {
            throw new IllegalArgumentException("Choose Starter or Pro.");
        }

        String priceId = priceId(plan, period);
        SessionCreateParams.Builder builder = SessionCreateParams.builder()
            .setMode(SessionCreateParams.Mode.SUBSCRIPTION)
            .setClientReferenceId(String.valueOf(user.getId()))
            .setSuccessUrl(frontendUrl + "/pricing?checkout=success")
            .setCancelUrl(frontendUrl + "/pricing?checkout=cancelled")
            .putMetadata("user_id", String.valueOf(user.getId()))
            .putMetadata("plan", plan.name())
            .setSubscriptionData(SessionCreateParams.SubscriptionData.builder()
                .putMetadata("user_id", String.valueOf(user.getId()))
                .putMetadata("plan", plan.name())
                .build())
            .addLineItem(SessionCreateParams.LineItem.builder()
                .setPrice(priceId)
                .setQuantity(1L)
                .build());

        if (notBlank(existingCustomerId)) {
            builder.setCustomer(existingCustomerId);
        } else {
            builder.setCustomerEmail(user.getEmail());
        }

        Session session = Session.create(builder.build(), requestOptions());
        return session.getUrl();
    }

    /** The Stripe-hosted portal for changing a card or cancelling. */
    public String portalUrl(String customerId) throws StripeException {
        requireConfigured();
        if (!notBlank(customerId)) {
            throw new IllegalStateException("This account has no billing customer yet.");
        }

        com.stripe.param.billingportal.SessionCreateParams params =
            com.stripe.param.billingportal.SessionCreateParams.builder()
                .setCustomer(customerId)
                .setReturnUrl(frontendUrl + "/billing")
                .build();

        com.stripe.model.billingportal.Session session =
            com.stripe.model.billingportal.Session.create(params, requestOptions());
        return session.getUrl();
    }

    /**
     * Schedules a cancellation at the end of the paid period. The customer keeps
     * the allowance they already paid for, and Stripe stops the next renewal.
     * This is deliberately not an immediate cancel: taking access away the
     * moment someone clicks would be the opposite of the pricing promise.
     *
     * @return the last moment of the paid period, when Stripe reports one
     */
    public LocalDateTime cancelAtPeriodEnd(String subscriptionId) throws StripeException {
        requireConfigured();
        if (!notBlank(subscriptionId)) {
            throw new IllegalStateException("This account has no Stripe subscription to cancel.");
        }

        com.stripe.model.Subscription subscription =
            com.stripe.model.Subscription.retrieve(subscriptionId, requestOptions());
        com.stripe.model.Subscription updated = subscription.update(
            SubscriptionUpdateParams.builder().setCancelAtPeriodEnd(true).build(),
            requestOptions());
        return currentPeriodEnd(updated);
    }

    /**
     * Verifies the Stripe signature and applies the event. Signature verification
     * is the authentication for this route: it is deliberately public at the HTTP
     * layer because Stripe cannot carry a Pelagic JWT.
     */
    @Transactional
    public void handleWebhook(String payload, String signature)
        throws SignatureVerificationException {
        if (!isConfigured()) {
            throw new IllegalStateException("Billing is not configured.");
        }
        if (!notBlank(signature)) {
            throw new IllegalArgumentException("Missing Stripe-Signature header.");
        }

        Event event = Webhook.constructEvent(payload, signature, webhookSecret);
        String eventId = trim(event.getId());
        if (!notBlank(eventId)) {
            throw new IllegalArgumentException("Stripe event has no id.");
        }

        // Stripe retries until it receives a 2xx. The unique id makes the retry
        // a no-op instead of a second entitlement change.
        if (webhookEvents.existsByEventId(eventId)) {
            log.info("Stripe event {} was already processed; acknowledging the duplicate.", eventId);
            return;
        }

        StripeObject object = event.getDataObjectDeserializer().getObject().orElse(null);
        if (object == null) {
            log.warn("Stripe event {} had no deserializable object", eventId);
            record(event, null, null, "UNREADABLE");
            return;
        }

        String subscriptionId = subscriptionIdOf(object);
        Long userId = userIdOf(object);

        // A late older event must not undo a newer one. Stripe does not promise
        // delivery order, and a stale cancellation arriving after a renewal
        // would otherwise end a live entitlement.
        if (isStale(event, subscriptionId)) {
            log.warn("Ignoring stale Stripe event {} ({}) for subscription {}: "
                    + "a newer event was already applied.",
                eventId, event.getType(), subscriptionId);
            record(event, subscriptionId, userId, "STALE");
            return;
        }

        String outcome = switch (event.getType()) {
            case "checkout.session.completed" -> {
                if (object instanceof Session session) {
                    handleCheckoutCompleted(session);
                    yield "APPLIED";
                }
                yield "IGNORED";
            }
            case "customer.subscription.created",
                 "customer.subscription.updated" -> {
                if (object instanceof com.stripe.model.Subscription subscription) {
                    handleSubscription(subscription, false);
                    yield "APPLIED";
                }
                yield "IGNORED";
            }
            case "customer.subscription.deleted" -> {
                if (object instanceof com.stripe.model.Subscription subscription) {
                    handleSubscription(subscription, true);
                    yield "APPLIED";
                }
                yield "IGNORED";
            }
            default -> {
                // Other events are not entitlement changes. Acknowledge and
                // record them so Stripe does not retry an event this service
                // does not use.
                yield "UNHANDLED";
            }
        };

        record(event, subscriptionId, userId, outcome);
    }

    private void handleCheckoutCompleted(Session session) {
        Long userId = parseLong(firstNonBlank(
            session.getMetadata() == null ? null : session.getMetadata().get("user_id"),
            session.getClientReferenceId()));
        if (userId == null || !userRepository.existsById(userId)) {
            log.warn("Stripe checkout {} did not name a live Pelagic account", session.getId());
            return;
        }

        SubscriptionPlan plan = parsePlan(session.getMetadata());
        subscriptionService.applyStripeCheckout(
            userId,
            session.getCustomer(),
            session.getSubscription(),
            plan);
    }

    private void handleSubscription(com.stripe.model.Subscription subscription, boolean deleted) {
        Map<String, String> metadata = subscription.getMetadata();
        Long userId = parseLong(metadata == null ? null : metadata.get("user_id"));
        SubscriptionPlan plan = parsePlan(metadata);
        SubscriptionStatus status = stripeStatus(subscription.getStatus());

        if (deleted) {
            subscriptionService.endStripeSubscription(userId, subscription.getCustomer(), subscription.getId());
            return;
        }

        if (userId != null && userRepository.existsById(userId)) {
            subscriptionService.applyStripeSubscription(
                userId,
                subscription.getCustomer(),
                subscription.getId(),
                plan,
                status,
                Boolean.TRUE.equals(subscription.getCancelAtPeriodEnd()),
                currentPeriodEnd(subscription));
            return;
        }

        // Older subscriptions may predate the metadata, or the account may have
        // been deleted. The customer id is the next-best key, and a status-only
        // update is still safer than creating a second entitlement row.
        subscriptionService.setStatusByStripeCustomer(subscription.getCustomer(), status);
    }

    /**
     * Stripe's newer subscription shape puts the period end on each item rather
     * than the subscription. Read the first item that has one; a missing value
     * is honest ("we do not know yet") rather than a guessed date.
     */
    private static LocalDateTime currentPeriodEnd(com.stripe.model.Subscription subscription) {
        if (subscription.getItems() == null || subscription.getItems().getData() == null) {
            return null;
        }
        for (com.stripe.model.SubscriptionItem item : subscription.getItems().getData()) {
            Long epoch = item.getCurrentPeriodEnd();
            if (epoch != null) {
                return LocalDateTime.ofInstant(Instant.ofEpochSecond(epoch), ZoneOffset.UTC);
            }
        }
        return null;
    }

    private static String subscriptionIdOf(StripeObject object) {
        if (object instanceof Session session) {
            return trimToNull(session.getSubscription());
        }
        if (object instanceof com.stripe.model.Subscription subscription) {
            return trimToNull(subscription.getId());
        }
        return null;
    }

    private static Long userIdOf(StripeObject object) {
        if (object instanceof Session session) {
            return parseLong(firstNonBlank(
                metadataValue(session.getMetadata(), "user_id"),
                session.getClientReferenceId()));
        }
        if (object instanceof com.stripe.model.Subscription subscription) {
            return parseLong(metadataValue(subscription.getMetadata(), "user_id"));
        }
        return null;
    }

    private boolean isStale(Event event, String subscriptionId) {
        if (!notBlank(subscriptionId) || event.getCreated() == null) {
            return false;
        }
        return webhookEvents
            .findTopBySubscriptionIdAndOutcomeOrderByEventCreatedDescIdDesc(subscriptionId, "APPLIED")
            .map(last -> event.getCreated() < last.getEventCreated())
            .orElse(false);
    }

    private void record(Event event, String subscriptionId, Long userId, String outcome) {
        webhookEvents.save(StripeWebhookEvent.builder()
            // The lookup above trims the id; store the same value so a retry
            // cannot miss the row because of incidental whitespace.
            .eventId(trim(event.getId()))
            .eventType(trim(event.getType()))
            .eventCreated(event.getCreated() == null ? 0L : event.getCreated())
            .subscriptionId(trimToNull(subscriptionId))
            .userId(userId)
            .outcome(outcome)
            .processedAt(Timestamps.now())
            .build());
    }

    private static String metadataValue(Map<String, String> metadata, String key) {
        return metadata == null ? null : metadata.get(key);
    }

    private RequestOptions requestOptions() {
        return RequestOptions.builder().setApiKey(secretKey).build();
    }

    private void requireConfigured() {
        if (!isConfigured()) {
            throw new IllegalStateException(
                "Billing is not configured. Set the Stripe secret, webhook secret and four price ids.");
        }
    }

    private String priceId(SubscriptionPlan plan, String period) {
        boolean annual = "annual".equalsIgnoreCase(trim(period));
        String priceId = switch (plan) {
            case STARTER -> annual ? starterAnnualPriceId : starterMonthlyPriceId;
            case PRO -> annual ? proAnnualPriceId : proMonthlyPriceId;
            case FREE -> "";
        };
        if (!notBlank(priceId)) {
            throw new IllegalStateException(
                "No Stripe price is configured for " + plan.name() + " " + (annual ? "annual" : "monthly") + ".");
        }
        return priceId;
    }

    private static SubscriptionPlan parsePlan(Map<String, String> metadata) {
        if (metadata == null) {
            return null;
        }
        return SubscriptionPlan.parse(metadata.get("plan")).orElse(null);
    }

    private static SubscriptionStatus stripeStatus(String stripeStatus) {
        if (stripeStatus == null) {
            return SubscriptionStatus.PAUSED;
        }
        return switch (stripeStatus) {
            case "active", "trialing" -> SubscriptionStatus.ACTIVE;
            // past_due, unpaid, canceled, incomplete, incomplete_expired, paused
            // and any future status all fail closed.
            default -> SubscriptionStatus.PAUSED;
        };
    }

    private static Long parseLong(String value) {
        if (!notBlank(value)) {
            return null;
        }
        try {
            return Long.valueOf(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String firstNonBlank(String first, String second) {
        return notBlank(first) ? first : second;
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static String trimToNull(String value) {
        String trimmed = trim(value);
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
