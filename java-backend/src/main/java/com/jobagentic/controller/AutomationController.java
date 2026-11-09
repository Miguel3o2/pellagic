package com.jobagentic.controller;

import com.jobagentic.dto.ApplicationTaskResponse;
import com.jobagentic.dto.ApproveApplicationRequest;
import com.jobagentic.dto.AutomationTaskDetailResponse;
import com.jobagentic.dto.ErrorResponse;
import com.jobagentic.dto.FailApplicationRequest;
import com.jobagentic.dto.SkipApplicationRequest;
import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.AutomationService;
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

import java.util.Optional;

/**
 * The browser's side of automation.
 *
 * <p>The extension claims one task, receives the frozen packet, submits the real
 * form and reports one of three outcomes: submitted, failed, or blocked. There
 * is no route here that sends anything; the server cannot see the employer's
 * form, and pretending otherwise would make the history a fiction.
 */
@RestController
@RequestMapping("/api/automation")
public class AutomationController {

    private final AutomationService automationService;
    private final UserRepository userRepository;

    public AutomationController(AutomationService automationService, UserRepository userRepository) {
        this.automationService = automationService;
        this.userRepository = userRepository;
    }

    /** The account's tasks, newest first, including the skipped ones and why. */
    @GetMapping("/tasks")
    public ResponseEntity<?> tasks(Authentication authentication) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        return ResponseEntity.ok(automationService.list(user.getId()));
    }

    /**
     * A task with the packet it froze. This is a read, not a claim: the review
     * drawer can inspect a queued packet without taking it from the browser.
     */
    @GetMapping("/tasks/{id}")
    public ResponseEntity<?> task(Authentication authentication, @PathVariable Long id) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        Optional<AutomationTaskDetailResponse> task = automationService.detail(user.getId(), id);
        if (task.isEmpty()) {
            return notFound(id);
        }
        return ResponseEntity.ok(task.get());
    }

    /** Releases a packet that was frozen under the review gate. */
    @PostMapping("/tasks/{id}/approve")
    public ResponseEntity<?> approve(Authentication authentication,
                                     @PathVariable Long id,
                                     @Valid @RequestBody(required = false) ApproveApplicationRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        java.util.List<Integer> confirmed = request == null ? java.util.List.of() : request.getConfirmedAnswers();
        Optional<ApplicationTaskResponse> task = automationService.approve(user.getId(), id, confirmed);
        if (task.isEmpty()) {
            return notFound(id);
        }
        return ResponseEntity.ok(task.get());
    }

    /** Declines a packet, cancelling the run it would have sent. */
    @PostMapping("/tasks/{id}/skip")
    public ResponseEntity<?> skip(Authentication authentication,
                                  @PathVariable Long id,
                                  @Valid @RequestBody(required = false) SkipApplicationRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        String reason = request == null ? null : request.getReason();
        Optional<ApplicationTaskResponse> task = automationService.skipTask(user.getId(), id, reason);
        if (task.isEmpty()) {
            return notFound(id);
        }
        return ResponseEntity.ok(task.get());
    }

    /** Claims the oldest waiting task. 204 means there is nothing to do. */
    @PostMapping("/tasks/claim")
    public ResponseEntity<?> claim(Authentication authentication) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        Optional<AutomationTaskDetailResponse> claimed = automationService.claim(user.getId());
        if (claimed.isEmpty()) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok(claimed.get());
    }

    @PostMapping("/tasks/{id}/submitted")
    public ResponseEntity<?> submitted(Authentication authentication, @PathVariable Long id) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        Optional<ApplicationTaskResponse> task = automationService.submitted(user.getId(), id);
        if (task.isEmpty()) {
            return notFound(id);
        }
        return ResponseEntity.ok(task.get());
    }

    @PostMapping("/tasks/{id}/failed")
    public ResponseEntity<?> failed(Authentication authentication,
                                    @PathVariable Long id,
                                    @Valid @RequestBody FailApplicationRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        Optional<ApplicationTaskResponse> task =
            automationService.failed(user.getId(), id, request.getReason());
        if (task.isEmpty()) {
            return notFound(id);
        }
        return ResponseEntity.ok(task.get());
    }

    @PostMapping("/tasks/{id}/blocked")
    public ResponseEntity<?> blocked(Authentication authentication,
                                     @PathVariable Long id,
                                     @Valid @RequestBody FailApplicationRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        Optional<ApplicationTaskResponse> task =
            automationService.blocked(user.getId(), id, request.getReason());
        if (task.isEmpty()) {
            return notFound(id);
        }
        return ResponseEntity.ok(task.get());
    }

    private User currentUser(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            return null;
        }
        return userRepository.findByEmailIgnoreCase(authentication.getName()).orElse(null);
    }

    private ResponseEntity<ErrorResponse> sessionGone() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(error(
            HttpStatus.UNAUTHORIZED, "Unauthorized", "This account no longer exists."));
    }

    private ResponseEntity<ErrorResponse> notFound(Long id) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error(
            HttpStatus.NOT_FOUND, "Not found", "No task " + id + " belongs to this account."));
    }

    private ErrorResponse error(HttpStatus status, String error, String message) {
        return ErrorResponse.builder()
            .error(error)
            .message(message)
            .status(status.value())
            .build();
    }
}
