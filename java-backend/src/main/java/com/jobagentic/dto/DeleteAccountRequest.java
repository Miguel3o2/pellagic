package com.jobagentic.dto;

import com.jobagentic.util.InputLimits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Deleting an account is irreversible, so it takes two signals: the email typed
 * back as a deliberate act, and — for password accounts, which are the ones that
 * can be taken over — the password itself.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeleteAccountRequest {
    @NotBlank(message = "Type the account email to confirm")
    @Size(max = InputLimits.EMAIL_MAX_CHARS, message = "That email address is too long")
    private String email;

    /** Required only when the account signs in with a password. */
    @Size(max = InputLimits.PASSWORD_MAX_CHARS, message = "That password is too long")
    private String password;
}
