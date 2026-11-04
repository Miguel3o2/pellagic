package com.jobagentic.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import com.jobagentic.util.EmailAddress;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * A registered account. Rows are written by the local (email + password) signup
 * flow and by the OAuth2 callback. Email is stored lower-cased so the unique
 * constraint is case-insensitive in practice, and {@code emailCanonical} carries
 * the mailbox those spellings all resolve to.
 */
@Entity
@Table(
    name = "users",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_users_email", columnNames = "email"),
        @UniqueConstraint(name = "uk_users_provider", columnNames = {"provider", "provider_id"})
    }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
// Entities must not use a value-based equals/hashCode: identity is the id.
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @Column(name = "email", nullable = false, length = 255)
    private String email;

    /**
     * The mailbox {@link #email} resolves to, which is what the unique index is
     * built on. Folding Gmail's dots and '+' tags means one inbox cannot hold
     * several accounts. Set on creation and refreshed only when a confirmed
     * email change replaces the address.
     */
    @Column(name = "email_canonical", length = 255)
    private String emailCanonical;

    @Column(name = "name")
    private String name;

    /** LOCAL, GOOGLE or GITHUB. */
    @Column(name = "provider", length = 32)
    private String provider;

    @Column(name = "provider_id")
    private String providerId;

    @Column(name = "avatar_url", length = 512)
    private String avatarUrl;

    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified;

    /**
     * The Terms/Privacy version accepted when the account was created, and the
     * server timestamp of that acceptance. NULL on accounts created before this
     * was recorded; the product never invents agreement for them.
     */
    @Column(name = "terms_version", length = 32)
    private String termsVersion;

    @Column(name = "terms_accepted_at")
    private LocalDateTime termsAcceptedAt;

    @Column(name = "verification_code")
    private String verificationCode;

    @Column(name = "verification_code_expiry")
    private LocalDateTime verificationCodeExpiry;

    /**
     * The pending password reset, stored as a keyed hash exactly as the signup
     * code is. Kept apart from {@link #verificationCode} so a code issued for one
     * purpose cannot be spent on the other.
     */
    @Column(name = "password_reset_code")
    private String passwordResetCode;

    @Column(name = "password_reset_expiry")
    private LocalDateTime passwordResetExpiry;

    /**
     * An address waiting for proof that it belongs to this account. It is not
     * used for sign-in or mail until the code sent there is confirmed, so a
     * typo cannot lock someone out of the mailbox they still control.
     */
    @Column(name = "pending_email", length = 255)
    private String pendingEmail;

    @Column(name = "email_change_code")
    private String emailChangeCode;

    @Column(name = "email_change_expiry")
    private LocalDateTime emailChangeExpiry;

    /**
     * Which generation of tokens this account accepts. A token carries the value
     * that was current when it was signed, and the auth filter ignores one whose
     * version is stale — so bumping this signs out every session that was open
     * before the bump. It is what turns "I changed my password" into "whoever had
     * my password is out".
     */
    @Column(name = "token_version", nullable = false)
    private int tokenVersion;

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "last_login_at")
    private LocalDateTime lastLoginAt;

    @PrePersist
    void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (createdAt == null) {
            createdAt = now;
        }
        lastLoginAt = now;
        // Every creation path — signup and OAuth2 — gets the same canonical form.
        emailCanonical = EmailAddress.canonical(email);
    }

    // There is deliberately no @PreUpdate hook: "last sign-in" is set by the
    // login flow and nowhere else, so renaming an account does not look like a
    // new sign-in on the account page.
}
