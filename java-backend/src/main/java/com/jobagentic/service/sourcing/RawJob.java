package com.jobagentic.service.sourcing;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * A posting as one provider returned it, already mapped to the fields this app
 * understands but not yet stored.
 *
 * <p>Optional fields stay nullable on purpose. A missing location is not an
 * empty location, and "the board did not say whether this is remote" is not
 * the same answer as "it is on-site". The entity preserves that difference.
 *
 * <p>Salary follows the same rule. {@code salaryText} is the provider's own
 * wording, kept so the feed can show what the employer wrote. The numeric
 * fields are only filled when the provider supplied a currency and a pay
 * period, or when the wording could be read without guessing either. A number
 * with no currency is never converted, and a range with no period is never
 * annualised.
 */
public record RawJob(
    String externalId,
    String company,
    String title,
    String location,
    String url,
    String description,
    String department,
    String employmentType,
    Boolean remote,
    LocalDateTime postedAt,
    String salaryText,
    BigDecimal salaryMin,
    BigDecimal salaryMax,
    String salaryCurrency,
    String salaryPeriod
) {

    /**
     * Kept for the many callers that only carry the original ten fields. New
     * code should use the canonical constructor so salary is not silently lost.
     */
    public RawJob(String externalId,
                  String company,
                  String title,
                  String location,
                  String url,
                  String description,
                  String department,
                  String employmentType,
                  Boolean remote,
                  LocalDateTime postedAt) {
        this(externalId, company, title, location, url, description,
            department, employmentType, remote, postedAt,
            null, null, null, null, null);
    }
}
