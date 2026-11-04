package com.jobagentic.dto;

import com.jobagentic.util.InputLimits;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RegisterRequest {
    @NotBlank(message = "Name is required")
    @Size(max = InputLimits.NAME_MAX_CHARS, message = "That name is too long")
    private String name;

    @NotBlank(message = "Email is required")
    @Email(message = "Email must be valid")
    @Size(max = InputLimits.EMAIL_MAX_CHARS, message = "That email address is too long")
    private String email;

    @NotBlank(message = "Password is required")
    @Size(min = InputLimits.PASSWORD_MIN_CHARS, max = InputLimits.PASSWORD_MAX_CHARS,
        message = "Password must be between 8 and 72 characters")
    private String password;

    /**
     * The version of the Terms/Privacy page the browser displayed. The server
     * refuses a version it is not currently serving, so an old tab cannot
     * record agreement to a document the person never saw.
     */
    @NotBlank(message = "Terms version is required")
    private String termsVersion;

    @AssertTrue(message = "You must accept the Terms and Privacy Policy")
    private boolean acceptedTerms;
}
