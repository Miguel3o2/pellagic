package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** One resume version with its text. Only ever returned to its owner. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ResumeResponse {

    private Long id;

    private String name;

    private String content;

    /** SHA-256 of the exact text, hex. */
    private String contentHash;

    private LocalDateTime createdAt;
}
