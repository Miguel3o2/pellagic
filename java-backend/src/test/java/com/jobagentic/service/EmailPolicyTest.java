package com.jobagentic.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The signup rules, with DNS stubbed out so the outcomes are exact rather than
 * dependent on the network.
 */
class EmailPolicyTest {

    private static final String GMAIL_ONLY = "gmail.com,googlemail.com";

    @Test
    @DisplayName("accepts an allowed domain that can receive mail")
    void allowsGmail() {
        EmailPolicy policy = new EmailPolicy(domain -> true, GMAIL_ONLY, true);

        assertThat(policy.rejectionReason("someone@gmail.com")).isEmpty();
    }

    @Test
    @DisplayName("refuses another domain, and names the one that is expected")
    void refusesOtherDomains() {
        EmailPolicy policy = new EmailPolicy(domain -> true, GMAIL_ONLY, true);

        assertThat(policy.rejectionReason("someone@example.com"))
            .hasValueSatisfying(reason -> assertThat(reason).contains("Gmail"));
    }

    @Test
    @DisplayName("an existing account may move to a domain outside the signup allow-list")
    void changeSkipsTheSignupAllowList() {
        EmailPolicy policy = new EmailPolicy(domain -> true, GMAIL_ONLY, true);

        assertThat(policy.rejectionReason("someone@example.com")).isPresent();
        assertThat(policy.rejectionReasonForChange("someone@example.com")).isEmpty();
    }

    @Test
    @DisplayName("a change still refuses a domain that cannot receive the code")
    void changeStillChecksDeliverability() {
        EmailPolicy policy = new EmailPolicy(domain -> false, GMAIL_ONLY, true);

        assertThat(policy.rejectionReasonForChange("someone@example.com"))
            .hasValueSatisfying(reason -> assertThat(reason).contains("cannot receive mail"));
    }

    @Test
    @DisplayName("refuses a domain that cannot receive mail, so the code could never arrive")
    void refusesUndeliverableDomains() {
        EmailPolicy policy = new EmailPolicy(domain -> false, "gmail.com", true);

        assertThat(policy.rejectionReason("someone@gmail.com"))
            .hasValueSatisfying(reason -> assertThat(reason).contains("cannot receive mail"));
    }

    @Test
    @DisplayName("an empty allow-list accepts any domain, so the restriction is opt-in")
    void emptyAllowListAcceptsAnything() {
        EmailPolicy policy = new EmailPolicy(domain -> true, "", true);

        assertThat(policy.allowedDomains()).isEmpty();
        assertThat(policy.rejectionReason("someone@example.com")).isEmpty();
    }

    @Test
    @DisplayName("the DNS lookup is skipped entirely when the check is switched off")
    void skipsTheLookupWhenDisabled() {
        AtomicInteger lookups = new AtomicInteger();
        EmailPolicy policy = new EmailPolicy(
            domain -> {
                lookups.incrementAndGet();
                return false;
            },
            "",
            false);

        assertThat(policy.rejectionReason("someone@cannot.receive.mail")).isEmpty();
        assertThat(lookups).hasValue(0);
    }

    @Test
    @DisplayName("an address with no domain is refused outright")
    void refusesAnAddressWithoutADomain() {
        EmailPolicy policy = new EmailPolicy(domain -> true, GMAIL_ONLY, true);

        assertThat(policy.rejectionReason("not-an-address"))
            .hasValueSatisfying(reason -> assertThat(reason).contains("valid email"));
    }

    @Test
    @DisplayName("a domain is only looked up once, so signup is not slow")
    void cachesTheLookup() {
        AtomicInteger lookups = new AtomicInteger();
        EmailPolicy policy = new EmailPolicy(
            domain -> {
                lookups.incrementAndGet();
                return true;
            },
            "",
            true);

        policy.rejectionReason("one@example.com");
        policy.rejectionReason("two@example.com");

        assertThat(lookups).hasValue(1);
    }
}
