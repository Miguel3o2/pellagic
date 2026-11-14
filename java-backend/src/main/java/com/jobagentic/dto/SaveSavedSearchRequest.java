package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * The filters a person wants to save.
 *
 * <p>The shape mirrors the feed's query parameters on purpose: a saved search
 * is that query plus a name and an email switch. {@code digestEnabled} is a
 * boxed Boolean so an update that omits it can keep the current choice instead
 * of silently turning the email off.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SaveSavedSearchRequest {

    private String name;

    private String query;

    private String provider;

    private String location;

    private String workMode;

    private Integer postedWithinDays;

    private Boolean salaryOnly;

    private BigDecimal minSalary;

    private String salaryCurrency;

    private Boolean digestEnabled;
}
