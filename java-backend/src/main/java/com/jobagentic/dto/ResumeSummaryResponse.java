package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * One version as a list shows it: enough to choose between versions, without
 * carrying every version's full text through the wire.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ResumeSummaryResponse {

    private Long id;

    private String name;

    /** SHA-256 of the exact text, hex. */
    private String contentHash;

    /** Code points, so an emoji counts once rather than twice. */
    private int characters;

    /** True for the newest version — the one an application would use. */
    private boolean current;

    private LocalDateTime createdAt;
}
