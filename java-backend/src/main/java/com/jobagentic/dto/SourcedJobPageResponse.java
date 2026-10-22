package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** A page of the sourcing feed. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SourcedJobPageResponse {

    private List<SourcedJobSummaryResponse> items;

    private int page;

    private int limit;

    private long total;

    private boolean hasMore;
}
