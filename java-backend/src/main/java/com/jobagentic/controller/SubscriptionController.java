package com.jobagentic.controller;

import com.jobagentic.dto.ErrorResponse;
import com.jobagentic.dto.UpdateAutomationRequest;
import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.SubscriptionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * What the account is entitled to, and whether it has authorised unattended
 * applications.
 *
 * <p>Read-only except for the automation flag. A plan is bought, so it is not
 * something this API lets a caller award themselves. Stripe updates it through
 * the signed billing webhook when billing is configured; otherwise it is a
 * column changed by whoever operates the product.
 */
@RestController
@RequestMapping("/api/subscription")
public class SubscriptionController {

    private final SubscriptionService subscriptionService;
    private final UserRepository userRepository;

    public SubscriptionController(SubscriptionService subscriptionService,
                                  UserRepository userRepository) {
        this.subscriptionService = subscriptionService;
        this.userRepository = userRepository;
    }

    @GetMapping
    public ResponseEntity<?> get(Authentication authentication) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        return ResponseEntity.ok(subscriptionService.get(user.getId()));
    }

    @PatchMapping("/automation")
    public ResponseEntity<?> automation(Authentication authentication,
                                        @Valid @RequestBody UpdateAutomationRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        return ResponseEntity.ok(subscriptionService.setAutomation(
            user.getId(), request.getEnabled(), request.getRequireApproval()));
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
