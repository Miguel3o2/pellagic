package com.jobagentic.controller;

import com.jobagentic.dto.ErrorResponse;
import com.jobagentic.dto.SaveSourcedJobResponse;
import com.jobagentic.dto.SourcedJobDetailResponse;
import com.jobagentic.dto.SourcedJobPageResponse;
import com.jobagentic.dto.SourcingMatchRequest;
import com.jobagentic.dto.SourcingMatchResponse;
import com.jobagentic.dto.SourcingRefreshResponse;
import com.jobagentic.dto.SourcingStatusResponse;
import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.SourcingService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;

/**
 * The sourcing feed and the account's decisions about it.
 *
 * <p>Every route is authenticated. The postings are public, but the cache is
 * this deployment's work, the match decisions are personal, and an
 * unauthenticated refresh button would be an open invitation to use the server
 * as a proxy for six third-party APIs.
 */
@RestController
@RequestMapping("/api/sourcing")
public class SourcingController {

    private final SourcingService sourcingService;
    private final UserRepository userRepository;

    public SourcingController(SourcingService sourcingService, UserRepository userRepository) {
        this.sourcingService = sourcingService;
        this.userRepository = userRepository;
    }

    /** A page of active postings, newest first. */
    @GetMapping("/jobs")
    public ResponseEntity<?> jobs(Authentication authentication,
                                  @RequestParam(required = false) String q,
                                  @RequestParam(required = false) String provider,
                                  @RequestParam(required = false) String location,
                                  @RequestParam(required = false) String workMode,
                                  @RequestParam(required = false) Integer postedWithinDays,
                                  @RequestParam(required = false) BigDecimal minSalary,
                                  @RequestParam(required = false) String salaryCurrency,
                                  @RequestParam(defaultValue = "false") boolean salaryOnly,
                                  @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "30") int limit) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        SourcedJobPageResponse body = sourcingService.list(
            user.getId(), q, provider, location, workMode, postedWithinDays,
            minSalary, salaryCurrency, salaryOnly, page, limit);
        return ResponseEntity.ok(body);
    }

    @GetMapping("/jobs/{id}")
    public ResponseEntity<?> job(Authentication authentication, @PathVariable Long id) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        Optional<SourcedJobDetailResponse> found = sourcingService.find(user.getId(), id);
        return found.<ResponseEntity<?>>map(ResponseEntity::ok).orElseGet(() -> notFound(id));
    }

    /**
     * Scores the posting against the account's current resume and saves it to
     * the tracker. 201 means a new role; 200 means an existing row was
     * refreshed with the new score.
     */
    @PostMapping("/jobs/{id}/save")
    public ResponseEntity<?> save(Authentication authentication, @PathVariable Long id) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        Optional<SaveSourcedJobResponse> saved = sourcingService.save(user.getId(), id);
        if (saved.isEmpty()) {
            return notFound(id);
        }
        HttpStatus status = saved.get().isCreated() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(saved.get());
    }

    /**
     * Scores a bounded batch of postings this account has not decided about.
     * A missing body uses the service's defaults; the DTO is optional so a
     * simple "find me more" request does not need to invent numbers.
     */
    @PostMapping("/match")
    public ResponseEntity<?> match(Authentication authentication,
                                   @Valid @RequestBody(required = false) SourcingMatchRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        SourcingMatchResponse body = sourcingService.match(user.getId(), request);
        return ResponseEntity.ok(body);
    }

    /** Reads every configured board now. Shared lock and cooldown apply. */
    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(Authentication authentication) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        SourcingRefreshResponse body = sourcingService.refresh();
        return ResponseEntity.ok(body);
    }

    @GetMapping("/status")
    public ResponseEntity<?> status(Authentication authentication) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        SourcingStatusResponse body = sourcingService.status(user.getId());
        return ResponseEntity.ok(body);
    }

    /**
     * Hides one posting from this account's feed because the person says it has
     * closed. Account-scoped on purpose: one report does not close a posting for
     * everyone. Idempotent, so a double click is not an error.
     */
    @PostMapping("/jobs/{id}/report-expired")
    public ResponseEntity<?> reportExpired(Authentication authentication, @PathVariable Long id) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        if (!sourcingService.reportExpired(user.getId(), id)) {
            return notFound(id);
        }
        return ResponseEntity.ok(Map.of("ok", true));
    }

    /** Undoes the account's report, so a mistaken click is recoverable. */
    @DeleteMapping("/jobs/{id}/report-expired")
    public ResponseEntity<?> clearExpiredReport(Authentication authentication, @PathVariable Long id) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        if (!sourcingService.clearExpiredReport(user.getId(), id)) {
            return notFound(id);
        }
        return ResponseEntity.ok(Map.of("ok", true));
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
            HttpStatus.NOT_FOUND, "Not found", "No sourced role " + id + " exists."));
    }

    private ErrorResponse error(HttpStatus status, String error, String message) {
        return ErrorResponse.builder()
            .error(error)
            .message(message)
            .status(status.value())
            .build();
    }
}
