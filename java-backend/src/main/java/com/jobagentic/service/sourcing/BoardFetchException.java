package com.jobagentic.service.sourcing;

/**
 * A provider failed in a way the refresh should report and survive.
 *
 * <p>One board being down must not stop the others. The refresh catches this
 * per board, records the reason, and carries on; the next run tries again.
 */
public class BoardFetchException extends RuntimeException {

    public BoardFetchException(String message) {
        super(message);
    }

    public BoardFetchException(String message, Throwable cause) {
        super(message, cause);
    }
}
