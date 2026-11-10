package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * The outcome of a batch import. The client gets a per-row failure list rather
 * than one 400 for the whole batch, because a 200-row list with three bad rows
 * should still save the other 197.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ImportTrackedJobsResponse {

    private int total;

    private int created;

    private int updated;

    private int failed;

    private List<String> errors;
}
