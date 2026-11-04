package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** The signed-in account, as the account page needs it. Never includes the hash. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProfileResponse {
    private Long id;
    private String email;
    private String name;
    private boolean emailVerified;

    /** An address waiting for a code; null when no change is pending. */
    private String pendingEmail;

    private String provider;

    /** True when the account has a password it can change. OAuth-only accounts do not. */
    private boolean passwordLogin;

    private LocalDateTime createdAt;
    private LocalDateTime lastLoginAt;

    /** The Terms/Privacy version accepted at sign-up; null on older accounts. */
    private String termsVersion;
    private LocalDateTime termsAcceptedAt;
}
