package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One saved view of the feed.
 *
 * <p>The filter fields are returned as the person saved them, so the client can
 * put the form back exactly as it was. A null means "not narrowed"; the client
 * must not turn that into an empty filter.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SavedSearchResponse {

    private Long id;

    private String name;

    private String query;

    private String provider;

    private String location;

    /** REMOTE, HYBRID, ONSITE, or null for any. */
    private String workMode;

    private Integer postedWithinDays;

    private boolean salaryOnly;

    private BigDecimal minSalary;

    private String salaryCurrency;

    /** False keeps the view but stops the email. */
    private boolean digestEnabled;

    /** When this search was last included in a delivered email. */
    private LocalDateTime lastDigestAt;

    private LocalDateTime createdAt;
}
