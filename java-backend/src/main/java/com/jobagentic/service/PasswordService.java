package com.jobagentic.service;

import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Setting a password, and retiring what the old one could still open.
 *
 * <p>Changing a password and recovering a forgotten one are different journeys
 * with the same two obligations: encode the new one, and bump
 * {@link User#getTokenVersion()} so that every session signed in before the
 * change stops being accepted. The second obligation is the reason this is a
 * method rather than two lines in each caller — a password change that leaves the
 * old sessions alive is not a password change, and that rule should not be
 * something two places have to remember.
 */
@Service
public class PasswordService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    /**
     * A hash to compare against when there is no account to compare against.
     *
     * <p>Signing in used to short-circuit: an unknown address skipped bcrypt
     * entirely and answered in about 12 ms, while a real address spent 90 ms
     * hashing. That difference is an account oracle — anyone can sort a list of
     * addresses into "registered" and "not" without guessing a single password.
     *
     * <p>Comparing the supplied password against this hash when the lookup fails
     * makes both paths do the same work. The result is thrown away; only the time
     * it takes is doing anything.
     *
     * <p>It is generated once at startup from a random string rather than pasted
     * in, so it is always a well-formed hash for the configured encoder — a
     * hand-written constant would silently stop matching the encoder's cost
     * setting and quietly bring the gap back.
     */
    private final String dummyHash;

    public PasswordService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /** True when the raw password is already the one on this account. */
    public boolean matches(User user, String rawPassword) {
        return rawPassword != null
            && user.getPasswordHash() != null
            && passwordEncoder.matches(rawPassword, user.getPasswordHash());
    }

    /**
     * Does the same work as {@link #matches} and always answers false, for the
     * branch where there is no account. Callers must not skip it.
     */
    public boolean matchesNothing(String rawPassword) {
        passwordEncoder.matches(rawPassword == null ? "" : rawPassword, dummyHash);
        return false;
    }

    /**
     * Sets a new password and ends every session that was signed in before now.
     *
     * <p>The caller is expected to hand the account holder a freshly signed token
     * in the same breath. Without that, changing your own password would sign you
     * out of the browser you changed it from.
     */
    @Transactional
    public void replace(User user, String newPassword) {
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setTokenVersion(user.getTokenVersion() + 1);
        userRepository.save(user);
    }
}
