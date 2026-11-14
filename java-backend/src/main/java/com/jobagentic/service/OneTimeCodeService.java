package com.jobagentic.service;

import com.jobagentic.model.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HexFormat;

/**
 * The six-digit codes that arrive by email, and the machinery that gets them
 * there.
 *
 * <p>Confirming a new address and taking back an existing account need the same
 * four things: a code nobody can guess, a hash that a leaked database cannot be
 * walked back to that code, an expiry, and a delivery path that still works when
 * the mail server is down. Neither flow needs to know where the other keeps its
 * state, so the state stays with the caller and the rest lives here. That leaves
 * one implementation of the hashing to get right instead of two to keep in step.
 */
@Service
public class OneTimeCodeService {

    private static final Logger logger = LoggerFactory.getLogger(OneTimeCodeService.class);

    public static final int CODE_LENGTH = 6;
    public static final int CODE_EXPIRY_MINUTES = 10;

    /**
     * Domain separation: the key is derived from the JWT secret rather than being
     * the JWT secret, so the two uses can never be confused for one another, and
     * operators have no extra secret to configure.
     *
     * <p>The string is left exactly as it was when only signup used it. Changing
     * it would change the derived key, and every code sitting in an inbox right
     * now would stop being accepted.
     */
    private static final String KEY_PREFIX = "pelagic:verification-code:";

    private final SecureRandom random = new SecureRandom();
    private final ObjectProvider<JavaMailSender> mailSender;
    private final TransactionalMailService providerMail;
    private final String fromAddress;
    private final SecretKey codeKey;

    @Autowired
    public OneTimeCodeService(ObjectProvider<JavaMailSender> mailSender,
                              TransactionalMailService providerMail,
                              @Value("${app.mail.from}") String fromAddress,
                              @Value("${jwt.secret}") String jwtSecret) {
        this.mailSender = mailSender;
        this.providerMail = providerMail;
        this.fromAddress = fromAddress;
        this.codeKey = deriveKey(jwtSecret);
    }

    /**
     * Kept for the focused hashing tests, which have no mail stack to inject.
     * Spring uses the four-argument constructor above.
     */
    public OneTimeCodeService(ObjectProvider<JavaMailSender> mailSender,
                              @Value("${app.mail.from}") String fromAddress,
                              @Value("${jwt.secret}") String jwtSecret) {
        this(mailSender, null, fromAddress, jwtSecret);
    }

    /**
     * "sendgrid" or "postmark" when a hosted provider is configured, "email"
     * when SMTP is, otherwise "console".
     */
    public String deliveryMode() {
        if (providerMail != null && providerMail.isConfigured()) {
            return providerMail.providerName();
        }
        return mailSender.getIfAvailable() == null ? "console" : "email";
    }

    /** A fresh code. Where its hash is kept is the caller's decision. */
    public String newCode() {
        return String.format("%0" + CODE_LENGTH + "d", random.nextInt((int) Math.pow(10, CODE_LENGTH)));
    }

    public LocalDateTime expiryFromNow() {
        return LocalDateTime.now().plusMinutes(CODE_EXPIRY_MINUTES);
    }

    /**
     * HMAC-SHA256 rather than a password hash: a six-digit code has only a million
     * possibilities, which is cheap to enumerate offline. Keying the hash with a
     * server secret means a leaked database alone does not let anyone recover a
     * pending code.
     */
    public String hash(String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(codeKey);
            return HexFormat.of().formatHex(mac.doFinal(code.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException | java.security.InvalidKeyException e) {
            throw new IllegalStateException("HmacSHA256 is required but unavailable", e);
        }
    }

    /**
     * Compared in constant time, so a wrong code cannot be walked in byte by byte
     * against the stored hash.
     */
    public boolean matches(String code, String storedHash) {
        if (code == null || storedHash == null) {
            return false;
        }
        return MessageDigest.isEqual(
            hash(code).getBytes(StandardCharsets.UTF_8),
            storedHash.getBytes(StandardCharsets.UTF_8));
    }

    /** Sends a code, falling back to the log when there is no mail server or it refuses. */
    public void deliverCode(User user, String code, String subject, String body) {
        send(user.getEmail(), subject, body, code);
    }

    /**
     * Sends a code to an address the account does not own yet. Email change has
     * to prove control of the new mailbox before the old address stops working,
     * so this deliberately does not take a {@link User}.
     */
    public void deliverCodeTo(String address, String code, String subject, String body) {
        send(address, subject, body, code);
    }

    /**
     * Sends an email that carries no code. Used to tell someone their account has
     * no password to reset, rather than leaving them watching an inbox for
     * something that was never going to arrive.
     */
    public void deliverNotice(User user, String subject, String body) {
        send(user.getEmail(), subject, body, null);
    }

    /** Sends a no-code notice to an arbitrary address, such as the old one after a change. */
    public void deliverNoticeTo(String address, String subject, String body) {
        send(address, subject, body, null);
    }

    /**
     * Sends a no-code message and reports whether the channel accepted it.
     *
     * <p>The saved-search digest needs the answer: it moves each search's
     * "last emailed" clock only after a successful send, so a failed message is
     * retried next run instead of silently skipping that window. A console
     * fallback counts as delivered, because with no mail server configured the
     * console is the channel.
     */
    public boolean deliverNoticeReported(String address, String subject, String body) {
        return send(address, subject, body, null);
    }

    private boolean send(String address, String subject, String body, String codeForConsole) {
        if (providerMail != null && providerMail.isConfigured()) {
            try {
                providerMail.send(address, subject, body);
                logger.info("Emailed \"{}\" to {} via {}", subject, address, providerMail.providerName());
                return true;
            } catch (TransactionalMailService.MailDeliveryException ex) {
                // Same rule as SMTP: a failed send is not a reason to print a live
                // code. The caller can ask for another code, and the provider's
                // dashboard is where the delivery failure belongs.
                logger.warn("Could not email \"{}\" to {} via {} ({}). The {} was NOT delivered "
                    + "and is deliberately not written to the log.",
                    subject, address, providerMail.providerName(), ex.getMessage(),
                    codeForConsole == null ? "message" : "code");
                return false;
            }
        }

        JavaMailSender sender = mailSender.getIfAvailable();

        if (sender == null) {
            logLocally(address, subject, codeForConsole);
            return true;
        }

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(address);
        message.setSubject(subject);
        message.setText(body);

        try {
            sender.send(message);
            logger.info("Emailed \"{}\" to {}", subject, address);
            return true;
        } catch (MailException ex) {
            // Deliberately no fallback to the log here.
            //
            // It used to print the code, on the reasoning that a mail hiccup should
            // not cost someone their account. The cost of that reasoning is bigger
            // than it looks: this is the one place where a live six-digit code — for
            // a new account, or for a password reset on an existing one — would be
            // written to a log file. Logs are copied, shipped, rotated to disk and
            // read by people who are not the account holder, and a code in a log is
            // a working account-takeover. A short outage is the smaller harm.
            //
            // The console fallback still exists for the case it was written for —
            // no mail server configured at all, which is local development and is
            // refused outright under the prod profile by ProductionGuard.
            logger.warn("Could not email \"{}\" to {} ({}). The {} was NOT delivered and is "
                + "deliberately not written to the log; the person can ask for another.",
                subject, address, ex.getMessage(), codeForConsole == null ? "message" : "code");
            return false;
        }
    }

    /**
     * The development delivery channel: with no mail server configured, the console
     * is where the email would have gone, so it prints what the email would.
     *
     * <p>This is the only place a code reaches the log, and it is reachable only
     * when no mail server exists — which {@link com.jobagentic.config.ProductionGuard}
     * refuses to allow under the {@code prod} profile. The wording says so, because
     * the alternative is someone reading a deployed log and mistaking this for
     * normal operation.
     */
    private void logLocally(String address, String subject, String codeForConsole) {
        if (codeForConsole == null) {
            logger.info("[no mail server] Would have emailed \"{}\" to {}", subject, address);
            return;
        }

        logger.info("==================================================");
        logger.info("DEVELOPMENT ONLY - no mail server is configured.");
        logger.info("CODE FOR: {}", address);
        logger.info("CODE: {}", codeForConsole);
        logger.info("EXPIRES IN: {} minutes", CODE_EXPIRY_MINUTES);
        logger.info("==================================================");
    }

    private static SecretKey deriveKey(String jwtSecret) {
        try {
            byte[] key = MessageDigest.getInstance("SHA-256")
                .digest((KEY_PREFIX + jwtSecret).getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(key, "HmacSHA256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required but unavailable", e);
        }
    }
}
