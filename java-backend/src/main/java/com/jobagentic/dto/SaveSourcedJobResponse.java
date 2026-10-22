package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * The tracker row a sourced posting became, and whether saving created it or
 * refreshed a row that was already there.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SaveSourcedJobResponse {

    private Long sourcedJobId;

    private boolean created;

    private TrackedJobResponse job;
}
