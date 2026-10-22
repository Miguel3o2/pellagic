package com.jobagentic.util;

/**
 * Ceilings for the strings a stranger can send us.
 *
 * <p>Minimums are the interesting half of validation and the half everyone writes.
 * These are the other half. Every one of them exists because the field is fed to
 * something that scales with its length, and without a ceiling that something is
 * the caller's to drive:
 *
 * <ul>
 *   <li>A password goes to BCrypt, whose cost grows with the input. BCrypt also
 *       ignores everything past the 72nd byte, so a longer one buys nothing and
 *       costs work on every attempt — sent by anyone, account or not.</li>
 *   <li>An address goes into a database column and back out in an email header.
 *       RFC 5321 caps a forward path at 254 characters, so anything longer cannot
 *       be delivered anyway.</li>
 *   <li>A name is stored and rendered. Nobody has a 10 KB name, and a row that
 *       large is only ever there because someone wanted it there.</li>
 * </ul>
 *
 * <p>The request-size filter caps the whole body too. These are finer, and they
 * say which field was wrong instead of rejecting the request wholesale.
 */
public final class InputLimits {

    /**
     * BCrypt's own limit. Bytes past this are silently discarded by the algorithm,
     * so accepting them would let two different passwords open the same account.
     * Applying it as a character count is the conservative reading: a multi-byte
     * character can only make the encoded form longer, never shorter.
     */
    public static final int PASSWORD_MAX_CHARS = 72;

    /** The shortest password worth calling one. */
    public static final int PASSWORD_MIN_CHARS = 8;

    /** The longest address RFC 5321 permits on the forward path. */
    public static final int EMAIL_MAX_CHARS = 254;

    /** Long enough for every real name, short enough to not be a payload. */
    public static final int NAME_MAX_CHARS = 200;

    private InputLimits() {
    }
}
