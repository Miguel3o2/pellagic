package com.jobagentic.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * "I have reviewed this packet and authorise it."
 *
 * <p>The hash is required rather than optional on purpose. Confirming by id
 * alone would let a client approve a packet it never displayed, which is the
 * exact drift the frozen packet exists to prevent.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConfirmApplicationRequest {

    @NotBlank(message = "The packet hash is required")
    @Size(max = 64, message = "That is not a packet hash")
    private String packetHash;
}
