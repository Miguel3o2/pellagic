package com.jobagentic.controller;

import com.jobagentic.dto.ErrorResponse;
import com.jobagentic.dto.SaveSavedSearchRequest;
import com.jobagentic.dto.SavedSearchResponse;
import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.SavedSearchService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Saved views of the feed, and the unsubscribe link the digest carries.
 *
 * <p>Everything except the unsubscribe route is authenticated. That route is
 * public because it is reached from an email client with no token; its
 * capability is the random {@code digestToken} in the link, and all it can do
 * is turn one saved search's email off.
 */
@RestController
@RequestMapping("/api/saved-searches")
public class SavedSearchController {

    private final SavedSearchService savedSearchService;
    private final UserRepository userRepository;

    public SavedSearchController(SavedSearchService savedSearchService,
                                 UserRepository userRepository) {
        this.savedSearchService = savedSearchService;
        this.userRepository = userRepository;
    }

    @GetMapping
    public ResponseEntity<?> list(Authentication authentication) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        List<SavedSearchResponse> body = savedSearchService.list(user.getId());
        return ResponseEntity.ok(body);
    }

    @PostMapping
    public ResponseEntity<?> create(Authentication authentication,
                                    @RequestBody SaveSavedSearchRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        SavedSearchResponse body = savedSearchService.create(user.getId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> update(Authentication authentication,
                                    @PathVariable Long id,
                                    @RequestBody SaveSavedSearchRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        SavedSearchResponse body = savedSearchService.update(user.getId(), id, request);
        if (body == null) {
            return notFound();
        }
        return ResponseEntity.ok(body);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(Authentication authentication, @PathVariable Long id) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        if (!savedSearchService.delete(user.getId(), id)) {
            return notFound();
        }
        return ResponseEntity.noContent().build();
    }

    /**
     * The one-click unsubscribe. It is a POST so a mail scanner that follows
     * links cannot disable someone's email by prefetching it; the frontend page
     * named in the email performs the call when the person clicks.
     */
    @PostMapping("/digest/unsubscribe")
    public ResponseEntity<?> unsubscribe(@RequestParam(required = false) String token) {
        boolean found = savedSearchService.unsubscribe(token);
        if (!found) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error(
                HttpStatus.NOT_FOUND, "Not found",
                "This unsubscribe link is not valid. Open your saved searches and turn the email off there."));
        }
        return ResponseEntity.ok().build();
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

    private ResponseEntity<ErrorResponse> notFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error(
            HttpStatus.NOT_FOUND, "Not found", "No saved search with that id exists."));
    }

    private ErrorResponse error(HttpStatus status, String error, String message) {
        return ErrorResponse.builder()
            .error(error)
            .message(message)
            .status(status.value())
            .build();
    }
}
