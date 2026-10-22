package com.jobagentic.controller;

import com.jobagentic.dto.ErrorResponse;
import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.PipelineService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The plan: what to do about each role being pursued, and when.
 *
 * <p>Read-only, and that is a design decision rather than a shortcut. Working out
 * what is owed and doing it are separate acts; this surface only ever reports, so
 * opening it can never move a role, send anything, or change what the user sees
 * anywhere else. Acting on a decision belongs to the step that asks for it.
 *
 * <p>The owner comes from the token, never from the request, so there is nothing
 * here for a caller to point at somebody else's pipeline.
 */
@RestController
@RequestMapping("/api/pipeline")
public class PipelineController {

    private final PipelineService pipelineService;
    private final UserRepository userRepository;

    public PipelineController(PipelineService pipelineService, UserRepository userRepository) {
        this.pipelineService = pipelineService;
        this.userRepository = userRepository;
    }

    @GetMapping("/plan")
    public ResponseEntity<?> plan(Authentication authentication) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        return ResponseEntity.ok(pipelineService.plan(user.getId()));
    }

    private User currentUser(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            return null;
        }
        return userRepository.findByEmailIgnoreCase(authentication.getName()).orElse(null);
    }

    /** A valid token for a row that no longer exists means the session is over. */
    private ResponseEntity<ErrorResponse> sessionGone() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ErrorResponse.builder()
            .error("Unauthorized")
            .message("This account no longer exists.")
            .status(HttpStatus.UNAUTHORIZED.value())
            .build());
    }
}
