package com.jobagentic.service.sourcing;

import java.time.LocalDateTime;

/**
 * A posting as one provider returned it, already mapped to the fields this app
 * understands but not yet stored.
 *
 * <p>Optional fields stay nullable on purpose. A missing location is not an
 * empty location, and "the board did not say whether this is remote" is not
 * the same answer as "it is on-site". The entity preserves that difference.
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
    LocalDateTime postedAt
) {
}
