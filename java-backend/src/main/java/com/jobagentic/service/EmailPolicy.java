package com.jobagentic.service;

import com.jobagentic.util.EmailAddress;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * The rules an address has to pass to create an account.
 *
 * <p>This is a deliberate limit on who can sign up, to make bulk or throwaway
 * registrations harder. It is worth being precise about what each rule actually
 * proves, because only the last one is real proof:
 *
 * <ol>
 *   <li><b>Restricted domains</b> — the address must be at one of the allowed
 *       domains (Gmail by default). Checked from the address alone, so it only
 *       proves the <em>name</em> looks acceptable.</li>
 *   <li><b>The domain can receive mail</b> — DNS must have MX or A records for
 *       it. This rejects invented domains and typos like {@code gmail.co}.</li>
 *   <li><b>The mailbox exists</b> — only the verification code proves this. No
 *       amount of checking at sign-up can tell whether a given Gmail inbox is
 *       real, so the code is what actually does the work; the rules above simply
 *       make fraud expensive instead of free.</li>
 * </ol>
 *
 * <p>An existing account changing its address is not a new registration, so it
 * skips the domain allow-list; it still has to pass the deliverability check,
 * because the change only completes when the code arrives.
 */
@Service
public class EmailPolicy {

    /** Domains checked once and remembered; the set of real domains is small. */
    private static final int MAX_CACHED_DOMAINS = 500;

    private final MailDomainLookup mailDomainLookup;
    private final List<String> allowedDomains;
    private final boolean verifyDomainHasMailRecords;
    private final Map<String, Boolean> deliverableDomains = new ConcurrentHashMap<>();

    public EmailPolicy(MailDomainLookup mailDomainLookup,
                       @Value("${app.signup.allowed-domains:}") String allowedDomains,
                       @Value("${app.signup.verify-domain-has-mx:true}") boolean verifyDomainHasMailRecords) {
        this.mailDomainLookup = mailDomainLookup;
        this.verifyDomainHasMailRecords = verifyDomainHasMailRecords;
        // An empty list means any domain is allowed; the allow-list is opt-in.
        this.allowedDomains = Arrays.stream(allowedDomains.split(","))
            .map(String::trim)
            .map(String::toLowerCase)
            .filter(domain -> !domain.isEmpty())
            .toList();
    }

    /**
     * @return empty when the address may register, otherwise the reason to show
     *         the person trying — phrased for them, not for a log
     */
    public Optional<String> rejectionReason(String email) {
        String domain = EmailAddress.domainOf(email);
        if (domain == null) {
            return Optional.of("Enter a valid email address.");
        }

        if (!allowedDomains.isEmpty() && !allowedDomains.contains(domain)) {
            return Optional.of("Sign-up is limited to " + describeAllowedDomains()
                + " addresses at the moment.");
        }

        return deliverabilityReason(email);
    }

    /**
     * The same address checks for an account that already exists. The sign-up
     * allow-list is deliberately skipped: it exists to constrain new accounts,
     * and an existing account moving to a work address should not be told that
     * "sign-up" is limited. Deliverability still matters, because the change
     * only completes when a code arrives at the new inbox.
     */
    public Optional<String> rejectionReasonForChange(String email) {
        return deliverabilityReason(email);
    }

    private Optional<String> deliverabilityReason(String email) {
        String domain = EmailAddress.domainOf(email);
        if (domain == null) {
            return Optional.of("Enter a valid email address.");
        }
        if (verifyDomainHasMailRecords && !domainIsDeliverable(domain)) {
            return Optional.of("The domain \"" + domain + "\" cannot receive mail, "
                + "so the verification code would never arrive. Check the address for a typo.");
        }
        return Optional.empty();
    }

    /** The domains sign-up is restricted to; empty when any domain is allowed. */
    public List<String> allowedDomains() {
        return allowedDomains;
    }

    private boolean domainIsDeliverable(String domain) {
        Boolean cached = deliverableDomains.get(domain);
        if (cached != null) {
            return cached;
        }

        boolean deliverable = mailDomainLookup.acceptsMail(domain);
        if (deliverableDomains.size() < MAX_CACHED_DOMAINS) {
            deliverableDomains.put(domain, deliverable);
        }
        return deliverable;
    }

    private String describeAllowedDomains() {
        return allowedDomains.stream()
            .map(EmailPolicy::friendlyName)
            .distinct()
            .collect(Collectors.joining(", "));
    }

    private static String friendlyName(String domain) {
        return switch (domain) {
            case "gmail.com", "googlemail.com" -> "Gmail";
            case "outlook.com", "hotmail.com", "live.com" -> "Outlook";
            case "yahoo.com" -> "Yahoo";
            case "icloud.com", "me.com" -> "iCloud";
            case "proton.me", "protonmail.com" -> "Proton";
            default -> domain;
        };
    }
}
