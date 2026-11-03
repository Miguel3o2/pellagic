package com.jobagentic.dto;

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
public class RequestEmailChangeRequest {

    @NotBlank(message = "New email is required")
    @Size(max = 255, message = "That email is too long")
    private String newEmail;
}
