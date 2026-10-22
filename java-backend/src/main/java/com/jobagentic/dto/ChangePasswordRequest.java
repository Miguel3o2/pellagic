package com.jobagentic.dto;

import com.jobagentic.util.InputLimits;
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
public class ChangePasswordRequest {
    @NotBlank(message = "Current password is required")
    @Size(max = InputLimits.PASSWORD_MAX_CHARS, message = "That password is too long")
    private String currentPassword;

    @NotBlank(message = "New password is required")
    @Size(min = InputLimits.PASSWORD_MIN_CHARS, max = InputLimits.PASSWORD_MAX_CHARS,
        message = "Password must be between 8 and 72 characters")
    private String newPassword;
}
