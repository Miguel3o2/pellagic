package com.jobagentic.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Sends one transactional message through a hosted provider.
 *
 * <p>This is deliberately a small adapter rather than a mail framework. The
 * product only needs three messages right now — signup verification, password
 * reset, and an address change — and each one is plain text. SendGrid and
 * Postmark both accept that over HTTPS, which avoids the deliverability work of
 * running SMTP ourselves and gives the operator one place to read bounces.
 *
 * <p>SMTP remains available through {@link OneTimeCodeService}: a local relay is
 * still the easiest way to develop, and an operator who already has a mail
 * server should not have to move to a vendor just to use this build. The
 * console fallback is likewise still there for a machine with no mail at all.
 */
@Service
public class TransactionalMailService {

    private static final Logger logger = LoggerFactory.getLogger(TransactionalMailService.class);

    private static final String SENDGRID_ENDPOINT = "https://api.sendgrid.com/v3/mail/send";
    private static final String POSTMARK_ENDPOINT = "https://api.postmarkapp.com/email";

    private final ObjectMapper json;
    private final String provider;
    private final String sendGridKey;
    private final String postmarkToken;
    private final String postmarkStream;
    private final String fromAddress;
    private final Duration timeout;
    private final HttpClient http;

    public TransactionalMailService(ObjectMapper json,
                                    @Value("${app.mail.provider:}") String provider,
                                    @Value("${app.mail.sendgrid-api-key:}") String sendGridKey,
                                    @Value("${app.mail.postmark-token:}") String postmarkToken,
                                    @Value("${app.mail.postmark-stream:outbound}") String postmarkStream,
                                    @Value("${app.mail.from}") String fromAddress,
                                    @Value("${app.mail.timeout-seconds:10}") int timeoutSeconds) {
        this.json = json;
        this.provider = resolveProvider(provider, sendGridKey, postmarkToken);
        this.sendGridKey = sendGridKey == null ? "" : sendGridKey.trim();
        this.postmarkToken = postmarkToken == null ? "" : postmarkToken.trim();
        this.postmarkStream = hasText(postmarkStream) ? postmarkStream.trim() : "outbound";
        this.fromAddress = fromAddress == null ? "" : fromAddress.trim();
        this.timeout = Duration.ofSeconds(Math.max(1, timeoutSeconds));
        this.http = HttpClient.newBuilder().connectTimeout(timeout).build();
    }

    /** The configured provider, or {@code "none"} when SMTP or console is the fallback. */
    public String providerName() {
        return provider;
    }

    public boolean isConfigured() {
        return !"none".equals(provider);
    }

    /**
     * Sends a plain-text message. The caller decides whether a failure should be
     * swallowed; this method throws so that decision stays visible.
     */
    public void send(String to, String subject, String text) {
        if (!isConfigured()) {
            throw new MailDeliveryException("No transactional mail provider is configured");
        }
        try {
            if ("sendgrid".equals(provider)) {
                sendWithSendGrid(to, subject, text);
            } else {
                sendWithPostmark(to, subject, text);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new MailDeliveryException("Mail delivery was interrupted", ex);
        } catch (IOException ex) {
            throw new MailDeliveryException("Could not reach the mail provider", ex);
        }
    }

    private void sendWithSendGrid(String to, String subject, String text)
        throws IOException, InterruptedException {
        Map<String, Object> body = Map.of(
            "personalizations", List.of(Map.of("to", List.of(Map.of("email", to)))),
            "from", Map.of("email", fromAddress),
            "subject", subject,
            "content", List.of(Map.of("type", "text/plain", "value", text))
        );
        HttpRequest request = HttpRequest.newBuilder(URI.create(SENDGRID_ENDPOINT))
            .timeout(timeout)
            .header("Authorization", "Bearer " + sendGridKey)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
            .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new MailDeliveryException("SendGrid returned HTTP " + response.statusCode());
        }
    }

    private void sendWithPostmark(String to, String subject, String text)
        throws IOException, InterruptedException {
        Map<String, Object> body = Map.of(
            "From", fromAddress,
            "To", to,
            "Subject", subject,
            "TextBody", text,
            "MessageStream", postmarkStream
        );
        HttpRequest request = HttpRequest.newBuilder(URI.create(POSTMARK_ENDPOINT))
            .timeout(timeout)
            .header("X-Postmark-Server-Token", postmarkToken)
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
            .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new MailDeliveryException("Postmark returned HTTP " + response.statusCode());
        }
    }

    /**
     * An explicit provider wins, but only when its credential exists. Otherwise
     * the build silently falls back to SMTP or the console, which is exactly the
     * wrong surprise in production, so an incomplete choice is logged once at
     * startup and treated as "not configured".
     */
    private static String resolveProvider(String requested, String sendGridKey, String postmarkToken) {
        String wanted = requested == null ? "" : requested.trim().toLowerCase(Locale.ROOT);
        if (!wanted.isEmpty()) {
            if ("sendgrid".equals(wanted) && hasText(sendGridKey)) {
                return "sendgrid";
            }
            if ("postmark".equals(wanted) && hasText(postmarkToken)) {
                return "postmark";
            }
            if ("smtp".equals(wanted) || "console".equals(wanted)) {
                return "none";
            }
            logger.warn("MAIL_PROVIDER={} is not usable (missing credential or unknown value); "
                + "falling back to SMTP or the console", requested);
            return "none";
        }
        if (hasText(sendGridKey)) {
            return "sendgrid";
        }
        if (hasText(postmarkToken)) {
            return "postmark";
        }
        return "none";
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    /** A provider failure. The message never contains the code or the address. */
    public static class MailDeliveryException extends RuntimeException {
        public MailDeliveryException(String message) {
            super(message);
        }

        public MailDeliveryException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
