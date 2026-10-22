package com.jobagentic.util;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * Where a moment gets written down.
 *
 * <p>Every timestamp column in this schema is a {@code TIMESTAMP}, and both
 * engines behind it — the embedded H2 default and PostgreSQL in production —
 * keep microseconds. {@link LocalDateTime} carries nanoseconds. Writing the raw
 * value therefore stores something the reader never gets back, and because the
 * engines <em>round</em> rather than truncate, a date read back from the
 * database can be later than the moment it records. For a column the pipeline
 * measures waits against, "applied at 09:00:00.0000005" coming back as
 * "09:00:00.000001" is the wrong kind of surprise.
 *
 * <p>Truncating at the source means what is written is what is read: a value
 * survives a round trip unchanged, and two dates that named the same moment stay
 * equal after one of them has been through the database.
 *
 * <p>Truncation, not rounding, so the stored date is never later than the moment
 * it describes.
 */
public final class Timestamps {

    private Timestamps() {
    }

    /** The current moment, at the precision the database can actually keep. */
    public static LocalDateTime now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
    }
}
