package com.jobagentic.dto;

import com.jobagentic.util.InputLimits;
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
public class ResetPasswordRequest {

    @NotBlank(message = "Email is required")
    @Email(message = "Email must be valid")
    @Size(max = InputLimits.EMAIL_MAX_CHARS, message = "That email address is too long")
    private String email;

    @NotBlank(message = "Reset code is required")
    @Size(min = 6, max = 6, message = "The reset code is six digits")
    private String code;

    @NotBlank(message = "New password is required")
    @Size(min = InputLimits.PASSWORD_MIN_CHARS, max = InputLimits.PASSWORD_MAX_CHARS,
        message = "Password must be between 8 and 72 characters")
    private String newPassword;
}
