package com.jobagentic.controller;

import com.jobagentic.dto.ErrorResponse;
import com.jobagentic.dto.ImportTrackedJobsRequest;
import com.jobagentic.dto.ImportTrackedJobsResponse;
import com.jobagentic.dto.SaveTrackedJobRequest;
import com.jobagentic.dto.TrackedJobDetailResponse;
import com.jobagentic.dto.TrackedJobEventResponse;
import com.jobagentic.dto.TrackedJobResponse;
import com.jobagentic.dto.UpdateTrackedJobRequest;
import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.TrackedJobImportService;
import com.jobagentic.service.TrackedJobService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The tracker: the roles a person is pursuing, and where each one stands.
 *
 * <p>Every route is authenticated and always acts on the caller's own rows — the
 * owner comes from the token, never from the request body, so an id in the URL
 * can only ever reach the caller's own history.
 */
@RestController
@RequestMapping("/api/tracker")
public class TrackerController {

    private final TrackedJobService trackedJobService;
    private final TrackedJobImportService trackedJobImportService;
    private final UserRepository userRepository;

    public TrackerController(TrackedJobService trackedJobService,
                             TrackedJobImportService trackedJobImportService,
                             UserRepository userRepository) {
        this.trackedJobService = trackedJobService;
        this.trackedJobImportService = trackedJobImportService;
        this.userRepository = userRepository;
    }

    @GetMapping
    public ResponseEntity<?> list(Authentication authentication) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        return ResponseEntity.ok(trackedJobService.list(user.getId()));
    }

    /** Creates the row, or refreshes the one already saved for this posting. */
    @PostMapping
    public ResponseEntity<?> save(Authentication authentication,
                                  @Valid @RequestBody SaveTrackedJobRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        TrackedJobService.Saved saved = trackedJobService.save(user.getId(), request);
        return ResponseEntity.status(saved.created() ? HttpStatus.CREATED : HttpStatus.OK).body(saved.job());
    }

    /**
     * Saves a batch of roles from an exported list or a captured page. The
     * response reports per-row failures so a mostly good list still lands.
     */
    @PostMapping("/import")
    public ResponseEntity<?> importJobs(Authentication authentication,
                                        @Valid @RequestBody ImportTrackedJobsRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        ImportTrackedJobsResponse result = trackedJobImportService.importJobs(user.getId(), request);
        return ResponseEntity.ok(result);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> find(Authentication authentication, @PathVariable Long id) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        Optional<TrackedJobDetailResponse> detail = trackedJobService.find(user.getId(), id);
        if (detail.isEmpty()) {
            return notFound(id);
        }
        return ResponseEntity.ok(detail.get());
    }

    @PatchMapping("/{id}")
    public ResponseEntity<?> update(Authentication authentication,
                                    @PathVariable Long id,
                                    @Valid @RequestBody UpdateTrackedJobRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        Optional<TrackedJobResponse> updated = trackedJobService.update(user.getId(), id, request);
        if (updated.isEmpty()) {
            return notFound(id);
        }
        return ResponseEntity.ok(updated.get());
    }

    /**
     * Where a role has been, oldest first. Guarded by the same ownership check as
     * the role itself, so a guessed id reaches neither the row nor its history.
     */
    @GetMapping("/{id}/events")
    public ResponseEntity<?> events(Authentication authentication, @PathVariable Long id) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        Optional<List<TrackedJobEventResponse>> history = trackedJobService.timeline(user.getId(), id);
        if (history.isEmpty()) {
            return notFound(id);
        }
        return ResponseEntity.ok(history.get());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(Authentication authentication, @PathVariable Long id) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        if (!trackedJobService.delete(user.getId(), id)) {
            return notFound(id);
        }
        return ResponseEntity.ok(Map.of("message", "Removed from the tracker."));
    }

    private User currentUser(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            return null;
        }
        return userRepository.findByEmailIgnoreCase(authentication.getName()).orElse(null);
    }

    /** A valid token for a row that no longer exists means the session is over. */
    private ResponseEntity<ErrorResponse> sessionGone() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(error(
            HttpStatus.UNAUTHORIZED, "Unauthorized", "This account no longer exists."));
    }

    private ResponseEntity<ErrorResponse> notFound(Long id) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error(
            HttpStatus.NOT_FOUND, "Not found", "No tracked role " + id + " belongs to this account."));
    }

    private ErrorResponse error(HttpStatus status, String error, String message) {
        return ErrorResponse.builder()
            .error(error)
            .message(message)
            .status(status.value())
            .build();
    }
}
