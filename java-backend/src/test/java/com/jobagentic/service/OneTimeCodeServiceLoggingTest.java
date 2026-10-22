package com.jobagentic.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.jobagentic.model.User;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Where a verification code is allowed to go.
 *
 * <p>The code is the whole of the proof that someone owns an address, so wherever
 * it is written is a place an attacker would rather have access to than the
 * mailbox. The log is the tempting one: it is easier to reach than the database
 * and nobody thinks of it as a secret store.
 *
 * <p>These tests exist because the code used to be written there on purpose. When
 * the mail server refused, the sender "fell back" to logging the code so the user
 * could still finish — which meant a mail outage, a rotated app password or a
 * rate limit turned every in-flight signup and password reset into a code sitting
 * in a log file.
 */
class OneTimeCodeServiceLoggingTest {

    private static final String SECRET = "test-only-secret-long-enough-for-hs256-signing-here";
    private static final String CODE = "424242";

    private Logger serviceLogger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void attachToTheServiceLogger() {
        serviceLogger = (Logger) LoggerFactory.getLogger(OneTimeCodeService.class);
        appender = new ListAppender<>();
        appender.start();
        serviceLogger.addAppender(appender);
    }

    @AfterEach
    void detach() {
        serviceLogger.detachAppender(appender);
    }

    @Test
    void aMailServerThatRefusesDoesNotSendTheCodeToTheLog() {
        JavaMailSender failing = mock(JavaMailSender.class);
        doThrow(new MailSendException("smtp is down")).when(failing).send(any(SimpleMailMessage.class));

        serviceWith(failing).deliverCode(user(), CODE, "Your code", "Your code is " + CODE);

        String logged = everythingLogged();
        assertTrue(logged.contains("Could not email"),
            "the failure should still be reported, so an operator can see the mail server is down");
        assertFalse(logged.contains(CODE),
            "a live code must never reach the log just because the mail server failed; "
                + "anyone who can read the log could then take the account");
    }

    @Test
    void withNoMailServerAtAllTheCodeGoesToTheConsoleAndSaysSo() {
        serviceWith(null).deliverCode(user(), CODE, "Your code", "Your code is " + CODE);

        String logged = everythingLogged();
        assertTrue(logged.contains(CODE),
            "local development has no other delivery channel, so the console has to carry it");
        assertTrue(logged.contains("DEVELOPMENT ONLY"),
            "and it has to say what it is, so a deployed log is not mistaken for normal operation");
    }

    @Test
    void aPlainNoticeNeverCarriesACodeEitherWay() {
        JavaMailSender failing = mock(JavaMailSender.class);
        doThrow(new MailSendException("smtp is down")).when(failing).send(any(SimpleMailMessage.class));

        serviceWith(failing).deliverNotice(user(), "About your account", "Use Google to sign in.");

        assertFalse(everythingLogged().contains(CODE));
    }

    private String everythingLogged() {
        List<ILoggingEvent> events = List.copyOf(appender.list);
        StringBuilder text = new StringBuilder();
        for (ILoggingEvent event : events) {
            text.append(event.getFormattedMessage()).append('\n');
        }
        return text.toString();
    }

    /**
     * A service backed by the given sender, or by nothing at all when the sender is
     * null — which is how Spring presents a missing {@code JavaMailSender}.
     */
    @SuppressWarnings("unchecked")
    private OneTimeCodeService serviceWith(JavaMailSender sender) {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(sender);
        return new OneTimeCodeService(provider, "pelagic@example.com", SECRET);
    }

    private User user() {
        return User.builder()
            .email("code.logging@example.com")
            .name("Code Logging")
            .provider("LOCAL")
            .build();
    }
}
