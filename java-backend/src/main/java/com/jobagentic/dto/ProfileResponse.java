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
    private String provider;

    /** True when the account has a password it can change. OAuth-only accounts do not. */
    private boolean passwordLogin;

    private LocalDateTime createdAt;
    private LocalDateTime lastLoginAt;
}
