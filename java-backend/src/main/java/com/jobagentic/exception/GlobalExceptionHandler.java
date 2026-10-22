package com.jobagentic.exception;

import com.jobagentic.dto.ErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.HashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger logger = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidationExceptions(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new HashMap<>();
        ex.getBindingResult().getAllErrors().forEach((error) -> {
            String fieldName = ((FieldError) error).getField();
            String errorMessage = error.getDefaultMessage();
            errors.put(fieldName, errorMessage);
        });

        return ResponseEntity.badRequest()
            .body(ErrorResponse.builder()
                .error("Validation failed")
                .message(errors.toString())
                .status(HttpStatus.BAD_REQUEST.value())
                .build());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgumentException(IllegalArgumentException ex) {
        return ResponseEntity.badRequest()
            .body(ErrorResponse.builder()
                .error("Invalid argument")
                .message(ex.getMessage())
                .status(HttpStatus.BAD_REQUEST.value())
                .build());
    }

    /**
     * A well-formed request that the current state does not allow: confirming an
     * application twice, preparing a second one for a role already applied to,
     * cancelling something already sent. 409 says "re-read the row", where 400
     * would say "fix the body".
     */
    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ErrorResponse> handleConflict(ConflictException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(ErrorResponse.builder()
                .error("Conflict")
                .message(ex.getMessage())
                .status(HttpStatus.CONFLICT.value())
                .build());
    }

    /**
     * A body that is too large, whether the container caught it or the
     * {@link com.jobagentic.config.RequestSizeLimitFilter} did.
     */
    @ExceptionHandler({
        org.springframework.web.multipart.MaxUploadSizeExceededException.class,
        org.springframework.web.util.NestedServletException.class
    })
    public ResponseEntity<ErrorResponse> handleTooLarge(Exception ex) {
        logger.warn("Rejected an oversized request: {}", ex.toString());
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
            .body(ErrorResponse.builder()
                .error("Request too large")
                .message("That request body is larger than this endpoint accepts.")
                .status(HttpStatus.PAYLOAD_TOO_LARGE.value())
                .build());
    }

    /** Malformed JSON, or a body that is not the shape the endpoint expects. */
    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadableBody(
            org.springframework.http.converter.HttpMessageNotReadableException ex) {
        logger.debug("Unreadable request body: {}", ex.toString());
        return ResponseEntity.badRequest()
            .body(ErrorResponse.builder()
                .error("Malformed request")
                .message("The request body could not be read. Check that it is valid JSON.")
                .status(HttpStatus.BAD_REQUEST.value())
                .build());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(NoResourceFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(ErrorResponse.builder()
                .error("Not found")
                .message("No endpoint matches " + ex.getResourcePath())
                .status(HttpStatus.NOT_FOUND.value())
                .build());
    }

    /**
     * A request that is wrong before the endpoint's own code ever runs.
     *
     * <p>These are all client mistakes — a missing query parameter, a parameter
     * that will not convert to the type the method declared, a header that is not
     * there, a verb the route does not answer, a content type it cannot read. Left
     * to the catch-all below they became 500s, which said "the server broke" when
     * the request was the problem, and filled the error log with stack traces for
     * traffic that was merely malformed. Some of it is probably a scanner.
     *
     * <p>One message for all of them, on purpose: the client is told what is wrong
     * with the request in general terms, and the exact binding failure stays out of
     * the response. A message that quoted the parameter name and the type it wanted
     * would hand a stranger a map of the API.
     */
    @ExceptionHandler({
        MissingServletRequestParameterException.class,
        MissingRequestHeaderException.class,
        MethodArgumentTypeMismatchException.class,
        HttpRequestMethodNotSupportedException.class,
        HttpMediaTypeNotSupportedException.class
    })
    public ResponseEntity<ErrorResponse> handleBadRequest(Exception ex) {
        HttpStatus status = HttpStatus.BAD_REQUEST;
        String message = "The request is missing something or is not in the shape this endpoint accepts.";

        if (ex instanceof HttpRequestMethodNotSupportedException) {
            status = HttpStatus.METHOD_NOT_ALLOWED;
            message = "That method is not allowed on this endpoint.";
        } else if (ex instanceof HttpMediaTypeNotSupportedException) {
            status = HttpStatus.UNSUPPORTED_MEDIA_TYPE;
            message = "That content type is not supported here. Send JSON.";
        }

        logger.debug("Rejected a malformed request: {}", ex.toString());
        return ResponseEntity.status(status)
            .body(ErrorResponse.builder()
                .error(status == HttpStatus.BAD_REQUEST ? "Bad request" : status.getReasonPhrase())
                .message(message)
                .status(status.value())
                .build());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGenericException(Exception ex) {
        logger.error("Unhandled exception", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(ErrorResponse.builder()
                .error("Internal server error")
                .message("Something went wrong while processing the request.")
                .status(HttpStatus.INTERNAL_SERVER_ERROR.value())
                .build());
    }
}
