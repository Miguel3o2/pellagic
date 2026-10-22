package com.jobagentic.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** A required skill the editor would not add, linked to the posting line and a next step. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GapItem {
    private String term;
    private String status;
    private String requirement;
    private String suggestion;
}
