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
public class LoginRequest {
    @NotBlank(message = "Email is required")
    @Email(message = "Email must be valid")
    @Size(max = InputLimits.EMAIL_MAX_CHARS, message = "That email address is too long")
    private String email;

    // Capped even though this is only ever compared: an uncapped password is an
    // uncapped BCrypt input, so a wrong guess can be made expensive on purpose.
    // Nothing longer than the cap can be a real password here, because every
    // password-setting path refuses one.
    @NotBlank(message = "Password is required")
    @Size(max = InputLimits.PASSWORD_MAX_CHARS, message = "That password is too long")
    private String password;
}
