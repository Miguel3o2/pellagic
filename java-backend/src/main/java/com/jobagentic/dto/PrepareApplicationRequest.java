package com.jobagentic.dto;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** "Prepare an application for this saved role." */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PrepareApplicationRequest {

    @NotNull(message = "A saved role is required")
    private Long trackedJobId;
}
