package com.jobagentic.service.sourcing;

import java.util.List;

/**
 * Reads one provider's public board API.
 *
 * <p>Implementations do no persistence and no scoring. They turn a provider's
 * JSON into {@link RawJob}s and stop there, which keeps each provider's quirks
 * testable without a database or a Spring context.
 */
public interface BoardClient {

    /** The provider name this client answers for, e.g. "greenhouse". */
    String provider();

    /**
     * Reads the whole board. A failure throws {@link BoardFetchException}; the
     * caller decides whether the rest of the refresh should continue.
     */
    List<RawJob> fetch(Board board);
}
