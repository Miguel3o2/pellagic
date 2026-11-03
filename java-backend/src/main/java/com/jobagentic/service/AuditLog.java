package com.jobagentic.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * A record of the things that change access to an account.
 *
 * <p>Ordinary request logging says a request happened. It does not answer the
 * question someone asks after a compromise: <em>when did the password change,
 * and from where?</em> Those events are rare and each one matters, so they get a
 * dedicated line with a stable prefix and the account's id rather than its
 * address — an audit trail is not a reason to copy personal data into a log that
 * is kept for longer than the account is.
 *
 * <p>This writes to the application log. A deployment that needs retention,
 * tamper evidence or an external sink should route this logger to one; the point
 * of the class is that the events exist and are emitted in one place, not that
 * this is a complete SIEM.
 */
@Service
public class AuditLog {

    private static final Logger audit = LoggerFactory.getLogger("com.jobagentic.audit");

    public void signedIn(Long userId, String method, String client) {
        write("SIGN_IN", userId, "method=" + method + " client=" + client);
    }

    public void signInFailed(String client, String reason) {
        // No address and no user id: this is a failed attempt, so there may be
        // no account, and the client is the only fact worth keeping.
        write("SIGN_IN_FAILED", null, "client=" + client + " reason=" + reason);
    }

    public void passwordChanged(Long userId, String how, String client) {
        write("PASSWORD_CHANGED", userId, "how=" + how + " client=" + client);
    }

    public void passwordResetRequested(Long userId, boolean accountExisted) {
        // Whether the address exists is exactly what the API refuses to say to
        // the caller. The log can say it, because the log is not the caller.
        write("PASSWORD_RESET_REQUESTED", userId, "accountExisted=" + accountExisted);
    }

    public void emailVerified(Long userId) {
        write("EMAIL_VERIFIED", userId, "");
    }

    public void emailChangeRequested(Long userId) {
        write("EMAIL_CHANGE_REQUESTED", userId, "");
    }

    public void emailChanged(Long userId) {
        write("EMAIL_CHANGED", userId, "");
    }

    public void emailChangeCancelled(Long userId) {
        write("EMAIL_CHANGE_CANCELLED", userId, "");
    }

    public void accountDeleted(Long userId) {
        write("ACCOUNT_DELETED", userId, "");
    }

    public void tokensRetired(Long userId, String why) {
        write("TOKENS_RETIRED", userId, "why=" + why);
    }

    private void write(String event, Long userId, String detail) {
        audit.info("{} user={} {}", event, userId == null ? "-" : userId,
            detail == null ? "" : detail);
    }
}
