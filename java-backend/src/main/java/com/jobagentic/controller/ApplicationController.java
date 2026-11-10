package com.jobagentic.controller;

import com.jobagentic.dto.ApplicationRunDetailResponse;
import com.jobagentic.dto.ApplicationRunEventResponse;
import com.jobagentic.dto.ApplicationRunResponse;
import com.jobagentic.dto.ConfirmApplicationRequest;
import com.jobagentic.dto.ErrorResponse;
import com.jobagentic.dto.FailApplicationRequest;
import com.jobagentic.dto.PrepareApplicationRequest;
import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.ApplicationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Optional;

/**
 * Applications, in the order a person makes them: prepare, review, confirm, and
 * only then report submitted.
 *
 * <p>Every route is authenticated and scoped to the caller's own runs. The
 * controller never decides whether a transition is allowed — {@link
 * ApplicationService} owns the state machine — it only turns "not yours" into a
 * 404 and "not now" into the service's 409.
 */
@RestController
@RequestMapping("/api/applications")
public class ApplicationController {

    private final ApplicationService applicationService;
    private final UserRepository userRepository;

    public ApplicationController(ApplicationService applicationService, UserRepository userRepository) {
        this.applicationService = applicationService;
        this.userRepository = userRepository;
    }

    /** Every attempt, newest first. An application can appear more than once. */
    @GetMapping
    public ResponseEntity<?> list(Authentication authentication) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        return ResponseEntity.ok(applicationService.list(user.getId()));
    }

    /**
     * Freezes a packet for the role's current report and resume. Returns 201 when
     * a new attempt was written, 200 when an open one already exists.
     */
    @PostMapping("/prepare")
    public ResponseEntity<?> prepare(Authentication authentication,
                                     @Valid @RequestBody PrepareApplicationRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        Optional<ApplicationService.Prepared> prepared =
            applicationService.prepare(user.getId(), request.getTrackedJobId());
        if (prepared.isEmpty()) {
            return notFound("No saved role " + request.getTrackedJobId() + " belongs to this account.");
        }
        ApplicationService.Prepared result = prepared.get();
        return ResponseEntity
            .status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
            .body(result.run());
    }

    /**
     * Account-scoped AI composition spend. This is a read-only ledger summary;
     * it is deliberately not part of the run list so a long history stays cheap.
     */
    @GetMapping("/costs")
    public ResponseEntity<?> costs(Authentication authentication) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        return ResponseEntity.ok(applicationService.costs(user.getId()));
    }

    /** One run with the frozen packet the customer reviews. */
    @GetMapping("/{id}")
    public ResponseEntity<?> find(Authentication authentication, @PathVariable Long id) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        Optional<ApplicationRunDetailResponse> run = applicationService.find(user.getId(), id);
        if (run.isEmpty()) {
            return notFound("No application " + id + " belongs to this account.");
        }
        return ResponseEntity.ok(run.get());
    }

    @GetMapping("/{id}/events")
    public ResponseEntity<?> timeline(Authentication authentication, @PathVariable Long id) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        Optional<List<ApplicationRunEventResponse>> events =
            applicationService.timeline(user.getId(), id);
        if (events.isEmpty()) {
            return notFound("No application " + id + " belongs to this account.");
        }
        return ResponseEntity.ok(events.get());
    }

    /** "I have seen this packet, and I authorise exactly this." */
    @PostMapping("/{id}/confirm")
    public ResponseEntity<?> confirm(Authentication authentication,
                                     @PathVariable Long id,
                                     @Valid @RequestBody ConfirmApplicationRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        Optional<ApplicationRunDetailResponse> run =
            applicationService.confirm(user.getId(), id, request.getPacketHash());
        if (run.isEmpty()) {
            return notFound("No application " + id + " belongs to this account.");
        }
        return ResponseEntity.ok(run.get());
    }

    /** Reported by the customer's browser after the real form was submitted. */
    @PostMapping("/{id}/submitted")
    public ResponseEntity<?> submitted(Authentication authentication, @PathVariable Long id) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        Optional<ApplicationRunResponse> run = applicationService.markSubmitted(user.getId(), id);
        if (run.isEmpty()) {
            return notFound("No application " + id + " belongs to this account.");
        }
        return ResponseEntity.ok(run.get());
    }

    /** The browser could not complete a confirmed submission. */
    @PostMapping("/{id}/failed")
    public ResponseEntity<?> failed(Authentication authentication,
                                    @PathVariable Long id,
                                    @Valid @RequestBody FailApplicationRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        Optional<ApplicationRunResponse> run =
            applicationService.markFailed(user.getId(), id, request.getReason());
        if (run.isEmpty()) {
            return notFound("No application " + id + " belongs to this account.");
        }
        return ResponseEntity.ok(run.get());
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<?> cancel(Authentication authentication, @PathVariable Long id) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        Optional<ApplicationRunResponse> run = applicationService.cancel(user.getId(), id);
        if (run.isEmpty()) {
            return notFound("No application " + id + " belongs to this account.");
        }
        return ResponseEntity.ok(run.get());
    }

    private User currentUser(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            return null;
        }
        return userRepository.findByEmailIgnoreCase(authentication.getName()).orElse(null);
    }

    /** A valid token for an account that no longer exists means the session is over. */
    private ResponseEntity<ErrorResponse> sessionGone() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(error(
            HttpStatus.UNAUTHORIZED, "Unauthorized", "This account no longer exists."));
    }

    private ResponseEntity<ErrorResponse> notFound(String message) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error(
            HttpStatus.NOT_FOUND, "Not found", message));
    }

    private ErrorResponse error(HttpStatus status, String error, String message) {
        return ErrorResponse.builder()
            .error(error)
            .message(message)
            .status(status.value())
            .build();
    }
}
