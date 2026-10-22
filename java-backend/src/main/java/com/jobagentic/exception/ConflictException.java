package com.jobagentic.exception;

/**
 * The request is well formed, but the thing it asks for is not allowed in the
 * state it is in — confirming an application twice, preparing a second one for a
 * role already applied to, cancelling something already sent.
 *
 * <p>400 says "your request was wrong"; this says "your request was fine, and
 * the answer is no". The distinction matters to a client deciding whether to fix
 * the body or re-read the row.
 */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
