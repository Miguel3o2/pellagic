package com.jobagentic.dto;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Why a person declined a packet. Optional: the action itself is the answer. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SkipApplicationRequest {

    @Size(max = 500, message = "That reason is too long (limit 500 characters)")
    private String reason;
}
