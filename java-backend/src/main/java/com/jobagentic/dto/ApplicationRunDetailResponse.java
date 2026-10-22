package com.jobagentic.dto;

import com.jobagentic.model.ApplicationPacket;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * A run with the packet it froze. This is the screen a customer reviews before
 * confirming: the role, the resume text that will be sent, the letter, and the
 * hash that those exact contents produce.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApplicationRunDetailResponse {

    private ApplicationRunResponse run;

    private ApplicationPacket packet;
}
