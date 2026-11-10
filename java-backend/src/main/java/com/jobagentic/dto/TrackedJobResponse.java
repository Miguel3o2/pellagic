package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One tracked role as the list shows it: the identity and pipeline state, plus
 * the headline score when the role has been evaluated. The posting text and the
 * full report stay out of it — a list of fifty roles should not carry fifty job
 * descriptions.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrackedJobResponse {

    private Long id;

    private String jobTitle;

    private String company;

    private String location;

    private String jobUrl;

    /** LIBRARY, PASTED, EVALUATION, SOURCED, or an imported site name. */
    private String source;

    /** True when the source labelled the posting an easy apply. */
    private boolean easyApply;

    /** The source's posted date, or null when it did not supply one. */
    private String postedAt;

    private String resumeName;

    /** Null until the role has been scored. */
    private Integer overall;

    private Integer confidence;

    private String verdict;

    private String status;

    /**
     * When the role was most recently moved into APPLIED, or null if it never
     * was. This is the date the pipeline is waiting on, and the reason the
     * tracker can say "applied nine days ago" at all.
     */
    private String appliedAt;

    private String notes;

    /** True when a saved report is attached and can be opened again. */
    private boolean hasReport;

    private String createdAt;

    private String updatedAt;
}
