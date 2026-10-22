package com.jobagentic.controller;

import com.jobagentic.dto.ApplicationProfileRequest;
import com.jobagentic.dto.ErrorResponse;
import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.ApplicationProfileService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The answers the browser executor is allowed to repeat.
 *
 * <p>Read and replaced as a whole. There is no field-level merge because the
 * form sends the complete profile, and a partial update would make "I cleared
 * this answer" indistinguishable from "I did not mention it".
 */
@RestController
@RequestMapping("/api/application-profile")
public class ApplicationProfileController {

    private final ApplicationProfileService profileService;
    private final UserRepository userRepository;

    public ApplicationProfileController(ApplicationProfileService profileService,
                                        UserRepository userRepository) {
        this.profileService = profileService;
        this.userRepository = userRepository;
    }

    @GetMapping
    public ResponseEntity<?> get(Authentication authentication) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        return ResponseEntity.ok(profileService.get(user));
    }

    @PutMapping
    public ResponseEntity<?> save(Authentication authentication,
                                  @Valid @RequestBody ApplicationProfileRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        return ResponseEntity.ok(profileService.update(user, request));
    }

    private User currentUser(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            return null;
        }
        return userRepository.findByEmailIgnoreCase(authentication.getName()).orElse(null);
    }

    private ResponseEntity<ErrorResponse> sessionGone() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ErrorResponse.builder()
            .error("Unauthorized")
            .message("This account no longer exists.")
            .status(HttpStatus.UNAUTHORIZED.value())
            .build());
    }
}
