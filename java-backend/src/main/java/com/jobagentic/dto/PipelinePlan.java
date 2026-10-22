package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * What to do about everything being pursued, in the order it is worth doing.
 *
 * <p>Items are ordered by when they are due, so the ones already owed come first
 * and the heads-up for next week sits at the bottom. {@code dueCount} is the
 * length of the part a person should look at today.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PipelinePlan {

    /** When this was worked out. A plan is a statement about a moment, not a standing truth. */
    private String generatedAt;

    /** How many items are due now. Everything else is a heads-up. */
    private int dueCount;

    private List<PipelinePlanItem> items;
}
