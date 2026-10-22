package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One thing to do about one role, and why.
 *
 * <p>The identity fields are copied rather than referenced so a plan can be read
 * without loading the tracker: a plan for twenty roles should not drag twenty
 * job descriptions with it, the same reason {@code TrackedJobResponse} leaves
 * the posting out.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PipelinePlanItem {

    /** The tracked role this is about. */
    private Long id;

    private String jobTitle;

    private String company;

    /** Where the role stands now, so the plan can be read without the tracker. */
    private String status;

    /** One of {@code PipelineAction}. */
    private String action;

    /** When this becomes worth doing, ISO-8601, in the same shape as the tracker's dates. */
    private String dueAt;

    /** True once {@code dueAt} is behind us. False means it is a heads-up, not a task. */
    private boolean overdue;

    /** Why, in a sentence built from the rule that produced it. Never model-written. */
    private String reason;
}
