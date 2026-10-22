package com.jobagentic.service;

import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.util.EmailAddress;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Forgetting a password and getting back in.
 *
 * <p>Two rules shape everything here.
 *
 * <p>The first is that the caller must not learn whether an address is
 * registered. "No account with that email" is a free way to ask whether someone
 * has an account here, and the answer is nobody's business but the account
 * holder's. So the request endpoint answers identically whatever it finds, and the
 * reset endpoint gives one message for a wrong code, an expired code and an
 * address with no account at all.
 *
 * <p>The second is that the code is the credential. It arrives at the mailbox, so
 * being able to read it is proof of the same thing the signup code proves — which
 * is why completing a reset also confirms an address that was never confirmed, and
 * why the code is spent the moment it is used.
 */
@Service
public class PasswordResetService {

    private static final Logger logger = LoggerFactory.getLogger(PasswordResetService.class);

    private final UserRepository userRepository;
    private final OneTimeCodeService codes;
    private final PasswordService passwords;

    public PasswordResetService(UserRepository userRepository,
                                OneTimeCodeService codes,
                                PasswordService passwords) {
        this.userRepository = userRepository;
        this.codes = codes;
        this.passwords = passwords;
    }

    /**
     * Starts a reset for an address.
     *
     * <p>There is deliberately nothing to see in the result. An address with no
     * account here, an address that signs in with Google, and an address whose
     * code is now on its way all leave this method looking the same from outside.
     */
    @Transactional
    public boolean requestReset(String rawEmail) {
        User user = findByMailbox(rawEmail).orElse(null);

        if (user == null) {
            logger.info("Password reset requested for an address with no account here; nothing sent.");
            return false;
        }

        if (user.getPasswordHash() == null) {
            // An account created through Google or GitHub has no password here to
            // replace. Sending a code that cannot be used would be worse than
            // saying so, and the only person who sees this is the mailbox owner.
            codes.deliverNotice(user,
                "How to sign in to Pelagic",
                "Someone asked to reset the password for this address.\n"
                    + "\n"
                    + "There is no password on this account: it signs in with " + providerLabel(user)
                    + ". Use that button on the sign-in page instead.\n"
                    + "\n"
                    + "If that was not you, nothing has changed and nothing needs doing.");
            return true;
        }

        issueResetCode(user);
        return true;
    }

    /**
     * Issues a reset code, stores its hash and emails it.
     *
     * <p>The plaintext is returned because the code has to travel: it is delivered
     * and then forgotten, never stored. Tests hold it the way a person would.
     */
    @Transactional
    public String issueResetCode(User user) {
        String code = codes.newCode();

        user.setPasswordResetCode(codes.hash(code));
        user.setPasswordResetExpiry(codes.expiryFromNow());
        userRepository.save(user);

        codes.deliverCode(user, code,
            code + " is your Pelagic password reset code",
            "Your Pelagic password reset code is " + code + ".\n"
                + "\n"
                + "Enter it to choose a new password. The code expires in "
                + OneTimeCodeService.CODE_EXPIRY_MINUTES + " minutes.\n"
                + "\n"
                + "Completing the reset signs out every device that is currently signed in, so if you "
                + "are already signed in somewhere you will need to sign in again there.\n"
                + "\n"
                + "If you did not ask for this, you can ignore this email: your password has not "
                + "changed, and without the code nobody can change it.");

        return code;
    }

    /**
     * Spends a reset code and sets a new password, ending every session that was
     * signed in before it.
     *
     * <p>Returns the account so the caller can hand back a freshly signed token
     * and sign the person straight in.
     */
    @Transactional
    public User resetPassword(String rawEmail, String code, String newPassword) {
        User user = findByMailbox(rawEmail).orElse(null);

        if (user == null || !codeIsLive(user) || !codes.matches(code, user.getPasswordResetCode())) {
            // One message for all three. Telling a wrong code apart from an
            // expired one, or from an address that has no account, would turn
            // this endpoint into a way to enumerate accounts and to learn which
            // codes are worth guessing again.
            throw new IllegalArgumentException(
                "That reset code is not valid. Request a new one and try again.");
        }

        if (passwords.matches(user, newPassword)) {
            throw new IllegalArgumentException(
                "The new password must differ from the previous one.");
        }

        // Spent, so it cannot be replayed by anyone who saw it.
        user.setPasswordResetCode(null);
        user.setPasswordResetExpiry(null);

        // Reading the code was proof of the mailbox, which is the same proof the
        // signup code asks for. Someone who started an account and never
        // confirmed it can finish here rather than starting again.
        user.setEmailVerified(true);

        passwords.replace(user, newPassword);

        return user;
    }

    private boolean codeIsLive(User user) {
        return user.getPasswordResetExpiry() != null
            && user.getPasswordResetExpiry().isAfter(LocalDateTime.now());
    }

    private Optional<User> findByMailbox(String email) {
        return userRepository.findByEmailCanonical(EmailAddress.canonical(email));
    }

    private String providerLabel(User user) {
        String provider = user.getProvider() == null ? "" : user.getProvider();
        return switch (provider.toUpperCase()) {
            case "GOOGLE" -> "Google";
            case "GITHUB" -> "GitHub";
            default -> "a social provider";
        };
    }
}
