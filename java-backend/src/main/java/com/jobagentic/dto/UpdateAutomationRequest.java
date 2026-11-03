package com.jobagentic.dto;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * The standing instruction. Required rather than defaulted: a missing boolean
 * must not be read as either "on" or "off" when the consequence is applications
 * going out.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateAutomationRequest {

    @NotNull(message = "Say whether automation should be on or off")
    private Boolean enabled;

    /**
     * Optional. When present, sets the review gate independently of the
     * standing instruction. Null means "leave the gate as it is", so an older
     * client that only knows about {@code enabled} cannot silently turn review
     * off.
     */
    private Boolean requireApproval;
}
