package com.jobagentic.controller;

import com.jobagentic.dto.ErrorResponse;
import com.jobagentic.dto.ResumeResponse;
import com.jobagentic.dto.ResumeSummaryResponse;
import com.jobagentic.dto.SaveResumeRequest;
import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.ResumeService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Optional;

/**
 * The resume the account keeps for its agents to use.
 *
 * <p>Every route is authenticated and acts only on rows owned by the caller: the
 * owner comes from the token, never from the body, so an id in the URL can only
 * reach the caller's own text.
 */
@RestController
@RequestMapping("/api/resumes")
public class ResumeController {

    private final ResumeService resumeService;
    private final UserRepository userRepository;

    public ResumeController(ResumeService resumeService, UserRepository userRepository) {
        this.resumeService = resumeService;
        this.userRepository = userRepository;
    }

    /** Versions, newest first. The first is the one an application would use. */
    @GetMapping
    public ResponseEntity<?> list(Authentication authentication) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        return ResponseEntity.ok(resumeService.list(user.getId()));
    }

    /**
     * Saves a new version, or returns the current one when the text is unchanged.
     * The status distinguishes the two: 201 when a row was written, 200 when the
     * save was a no-op.
     */
    @PostMapping
    public ResponseEntity<?> save(Authentication authentication,
                                  @Valid @RequestBody SaveResumeRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        ResumeService.Saved saved = resumeService.save(user.getId(), request);
        return ResponseEntity
            .status(saved.created() ? HttpStatus.CREATED : HttpStatus.OK)
            .body(saved.resume());
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> find(Authentication authentication, @PathVariable Long id) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        Optional<ResumeResponse> resume = resumeService.find(user.getId(), id);
        if (resume.isEmpty()) {
            return notFound(id);
        }
        return ResponseEntity.ok(resume.get());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(Authentication authentication, @PathVariable Long id) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        if (!resumeService.delete(user.getId(), id)) {
            return notFound(id);
        }
        return ResponseEntity.ok(Map.of("message", "Resume removed."));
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

    private ResponseEntity<ErrorResponse> notFound(Long id) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error(
            HttpStatus.NOT_FOUND, "Not found", "No resume " + id + " belongs to this account."));
    }

    private ErrorResponse error(HttpStatus status, String error, String message) {
        return ErrorResponse.builder()
            .error(error)
            .message(message)
            .status(status.value())
            .build();
    }
}
