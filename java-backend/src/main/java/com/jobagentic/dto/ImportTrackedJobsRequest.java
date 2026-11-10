package com.jobagentic.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * A batch of roles imported from a list or captured from a job page.
 *
 * <p>The source on the batch is the fallback for every row. A row may carry
 * its own source when a mixed list contains more than one site. The batch is
 * deliberately bounded: importing a list should be a handful of requests, not
 * an unbounded write that can exhaust the tracker in one call.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ImportTrackedJobsRequest {

    /** LINKEDIN, INDEED, GLASSDOOR, JOBSTREET, IMPORTED, CAPTURED or OTHER. */
    @Size(max = 32, message = "Source is too long")
    private String source;

    @NotEmpty(message = "Import at least one role")
    @Size(max = 200, message = "Import at most 200 roles at a time")
    private List<SaveTrackedJobRequest> jobs;
}
