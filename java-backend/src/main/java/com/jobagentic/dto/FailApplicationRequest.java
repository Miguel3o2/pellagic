package com.jobagentic.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** "The submission did not go through, and here is why." */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FailApplicationRequest {

    @NotBlank(message = "A failure needs a reason")
    @Size(max = 500, message = "That reason is too long (limit 500 characters)")
    private String reason;
}
