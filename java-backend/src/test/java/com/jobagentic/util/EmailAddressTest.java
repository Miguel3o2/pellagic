package com.jobagentic.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EmailAddressTest {

    @Test
    @DisplayName("dots in a Gmail address do not make a second mailbox")
    void foldsGmailDots() {
        assertThat(EmailAddress.canonical("first.last@gmail.com")).isEqualTo("firstlast@gmail.com");
    }

    @Test
    @DisplayName("a +tag points at the same Gmail mailbox")
    void foldsGmailTags() {
        assertThat(EmailAddress.canonical("first.last+news@gmail.com")).isEqualTo("firstlast@gmail.com");
    }

    @Test
    @DisplayName("googlemail.com is the same service as gmail.com")
    void foldsGooglemail() {
        assertThat(EmailAddress.canonical("First.Last@googlemail.com")).isEqualTo("firstlast@gmail.com");
    }

    @Test
    @DisplayName("other providers keep their dots, since they may treat them as significant")
    void leavesOtherDomainsAlone() {
        assertThat(EmailAddress.canonical("First.Last@Example.com")).isEqualTo("first.last@example.com");
    }

    @Test
    @DisplayName("normalising tidies whitespace and case")
    void normalises() {
        assertThat(EmailAddress.normalise("  Someone@Example.COM ")).isEqualTo("someone@example.com");
        assertThat(EmailAddress.normalise("   ")).isNull();
        assertThat(EmailAddress.normalise(null)).isNull();
    }

    @Test
    @DisplayName("the domain is whatever follows the last @")
    void readsTheDomain() {
        assertThat(EmailAddress.domainOf("someone@Gmail.com")).isEqualTo("gmail.com");
        assertThat(EmailAddress.domainOf("no-domain")).isNull();
        assertThat(EmailAddress.domainOf("trailing@")).isNull();
    }
}
