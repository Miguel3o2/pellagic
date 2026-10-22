package com.jobagentic.util;

/**
 * Normalisation for email addresses.
 *
 * <p>Two different things are derived from what someone types:
 *
 * <ul>
 *   <li>{@link #normalise} — trimmed and lower-cased. This is what gets stored
 *       and emailed to.</li>
 *   <li>{@link #canonical} — the underlying <em>mailbox</em>. Gmail ignores dots
 *       in the local part and treats everything after a {@code +} as a tag, and
 *       {@code googlemail.com} is the same service, so
 *       {@code j.doe+news@gmail.com}, {@code jdoe@gmail.com} and
 *       {@code J.Doe@googlemail.com} all reach one inbox. Without folding those
 *       together, "one account per person" is trivially bypassed by anyone
 *       willing to retype their own address.</li>
 * </ul>
 *
 * <p>Folding is deliberately limited to Gmail. Other providers are not uniform
 * about dots and tags — some treat them as significant — so for those the
 * canonical form is just the normalised address.
 */
public final class EmailAddress {

    private EmailAddress() {
    }

    /** Trimmed and lower-cased, or null if there was nothing to normalise. */
    public static String normalise(String email) {
        if (email == null) {
            return null;
        }
        String trimmed = email.trim().toLowerCase();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** The part after the last {@code @}, or null if the address has no domain. */
    public static String domainOf(String email) {
        String normalised = normalise(email);
        if (normalised == null) {
            return null;
        }
        int at = normalised.lastIndexOf('@');
        if (at < 0 || at == normalised.length() - 1) {
            return null;
        }
        return normalised.substring(at + 1);
    }

    /**
     * The mailbox this address resolves to, used for the uniqueness check. Falls
     * back to the normalised address whenever nothing can be folded.
     */
    public static String canonical(String email) {
        String normalised = normalise(email);
        if (normalised == null) {
            return null;
        }

        int at = normalised.lastIndexOf('@');
        if (at <= 0) {
            return normalised;
        }

        String local = normalised.substring(0, at);
        String domain = normalised.substring(at + 1);

        if (domain.equals("gmail.com") || domain.equals("googlemail.com")) {
            int plus = local.indexOf('+');
            if (plus >= 0) {
                local = local.substring(0, plus);
            }
            local = local.replace(".", "");
            // googlemail.com is Gmail, so both spellings must land on one row.
            return local + "@gmail.com";
        }

        return local + "@" + domain;
    }
}
