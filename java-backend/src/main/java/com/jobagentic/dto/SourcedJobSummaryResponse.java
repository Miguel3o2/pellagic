package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * One posting in the sourcing feed, without the description.
 *
 * <p>The description travels in the detail response instead: a page of thirty
 * postings should not carry thirty full job descriptions. The match fields are
 * this account's own; they are null when the person has not decided yet.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SourcedJobSummaryResponse {

    private Long id;

    private String provider;

    private String board;

    private String company;

    private String title;

    private String location;

    private String jobUrl;

    private String department;

    private String employmentType;

    private Boolean remote;

    /** REMOTE, HYBRID, ONSITE, or null when the posting does not say. */
    private String workMode;

    /** The provider's own salary sentence, shown as written. */
    private String salaryText;

    /** Amounts in the currency and period the provider stated. */
    private BigDecimal salaryMin;

    private BigDecimal salaryMax;

    private String salaryCurrency;

    /** YEAR, MONTH, WEEK, DAY or HOUR; null when the board did not say. */
    private String salaryPeriod;

    /**
     * The stated range as a yearly figure, for comparison only. Null when the
     * period is unknown; never a currency conversion.
     */
    private BigDecimal salaryAnnualMin;

    private BigDecimal salaryAnnualMax;

    /** ISO local date-time, or null when the board did not supply one. */
    private String postedAt;

    private String firstSeenAt;

    private String lastSeenAt;

    /** True when this account has a tracker row for the posting. */
    private boolean saved;

    /** The tracker row, when there is one. */
    private Long trackedJobId;

    /** SAVED or SKIPPED, or null when this account has not decided. */
    private String matchStatus;

    /** The score behind the decision, or null when there is no decision. */
    private Integer matchScore;
}

