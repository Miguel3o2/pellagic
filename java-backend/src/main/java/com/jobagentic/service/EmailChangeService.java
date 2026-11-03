package com.jobagentic.service;

import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.util.EmailAddress;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Moving an account to a new mailbox without giving an attacker a way in.
 *
 * <p>The address is not changed when it is submitted. A code goes to the new
 * mailbox, and only that proof moves the account; the old address stays
 * authoritative until then. A typo therefore costs one ignored email rather
 * than the account itself.
 *
 * <p>Confirmation also bumps the token generation and renames the encrypted
 * corpus files. The first signs out every session that knew the old identity;
 * the second keeps the account's consented samples attached to the new hash so
 * account deletion still reaches them.
 */
@Service
public class EmailChangeService {

    private final UserRepository users;
    private final OneTimeCodeService codes;
    private final EmailPolicy emailPolicy;
    private final ResumeCorpusStore corpus;
    private final AuditLog audit;

    public EmailChangeService(UserRepository users,
                              OneTimeCodeService codes,
                              EmailPolicy emailPolicy,
                              ResumeCorpusStore corpus,
                              AuditLog audit) {
        this.users = users;
        this.codes = codes;
        this.emailPolicy = emailPolicy;
        this.corpus = corpus;
        this.audit = audit;
    }

    /** Stores the proposed address, sends the proof, and returns the normalised address. */
    @Transactional
    public String request(User account, String rawEmail) {
        String newEmail = EmailAddress.normalise(rawEmail);
        if (newEmail == null || newEmail.isBlank()) {
            throw new IllegalArgumentException("Enter the email address you want to use.");
        }
        if (newEmail.equalsIgnoreCase(account.getEmail())) {
            throw new IllegalArgumentException("That is already your email address.");
        }

        String canonical = EmailAddress.canonical(newEmail);
        Optional<User> holder = users.findByEmailCanonical(canonical);
        if (holder.isPresent() && !holder.get().getId().equals(account.getId())) {
            throw new IllegalArgumentException("That address is already in use by another account.");
        }

        Optional<String> rejected = emailPolicy.rejectionReasonForChange(newEmail);
        if (rejected.isPresent()) {
            throw new IllegalArgumentException(rejected.get());
        }

        String code = codes.newCode();
        User user = users.findById(account.getId())
            .orElseThrow(() -> new IllegalArgumentException("That account no longer exists."));
        user.setPendingEmail(newEmail);
        user.setEmailChangeCode(codes.hash(code));
        user.setEmailChangeExpiry(codes.expiryFromNow());
        users.save(user);

        codes.deliverCodeTo(
            newEmail,
            code,
            "Confirm your new Pelagic email",
            "Use this code to finish changing your Pelagic email address:\n\n"
                + code + "\n\nIt expires in " + OneTimeCodeService.CODE_EXPIRY_MINUTES
                + " minutes. If you did not ask for this, ignore this message; your current address "
                + "still works."
        );
        codes.deliverNotice(
            user,
            "Your Pelagic email change was requested",
            "Someone asked to change the email on your Pelagic account to " + newEmail + ".\n\n"
                + "The change does not take effect until that inbox confirms the code. If this was not "
                + "you, change your password now and ignore the request."
        );
        audit.emailChangeRequested(user.getId());
        return newEmail;
    }

    /** Spends the code and returns the updated account, which the caller re-signs. */
    @Transactional
    public User confirm(User account, String rawCode) {
        User user = users.findById(account.getId())
            .orElseThrow(() -> new IllegalArgumentException("That account no longer exists."));
        String pending = user.getPendingEmail();
        if (pending == null || pending.isBlank()
            || user.getEmailChangeCode() == null || user.getEmailChangeExpiry() == null) {
            throw new IllegalArgumentException("There is no email change waiting. Start again.");
        }
        if (user.getEmailChangeExpiry().isBefore(LocalDateTime.now())) {
            clearPending(user);
            users.save(user);
            throw new IllegalArgumentException("That code expired. Start the change again.");
        }
        if (!codes.matches(rawCode == null ? "" : rawCode.trim(), user.getEmailChangeCode())) {
            throw new IllegalArgumentException("That code is not correct.");
        }

        String canonical = EmailAddress.canonical(pending);
        Optional<User> holder = users.findByEmailCanonical(canonical);
        if (holder.isPresent() && !holder.get().getId().equals(user.getId())) {
            throw new IllegalArgumentException("That address is already in use by another account.");
        }

        String oldEmail = user.getEmail();
        String oldHash = ResumeCorpusStore.subjectHash(oldEmail);
        String newHash = ResumeCorpusStore.subjectHash(pending);

        user.setEmail(pending);
        user.setEmailCanonical(canonical);
        user.setEmailVerified(true);
        user.setTokenVersion(user.getTokenVersion() + 1);
        clearPending(user);
        users.save(user);

        corpus.renameSubjectHash(oldHash, newHash);

        audit.emailChanged(user.getId());
        codes.deliverNoticeTo(
            oldEmail,
            "Your Pelagic email was changed",
            "The email on your Pelagic account was changed to " + pending + ".\n\n"
                + "If you did not make this change, reset the password on the account immediately."
        );
        return user;
    }

    /** Drops a pending change without touching the current address. */
    @Transactional
    public void cancel(User account) {
        User user = users.findById(account.getId())
            .orElseThrow(() -> new IllegalArgumentException("That account no longer exists."));
        clearPending(user);
        users.save(user);
        audit.emailChangeCancelled(user.getId());
    }

    private static void clearPending(User user) {
        user.setPendingEmail(null);
        user.setEmailChangeCode(null);
        user.setEmailChangeExpiry(null);
    }
}
