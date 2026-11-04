package com.jobagentic.controller;

import com.jobagentic.dto.ChangePasswordRequest;
import com.jobagentic.dto.ConfirmEmailChangeRequest;
import com.jobagentic.dto.DeleteAccountRequest;
import com.jobagentic.dto.ErrorResponse;
import com.jobagentic.dto.ProfileResponse;
import com.jobagentic.dto.RequestEmailChangeRequest;
import com.jobagentic.dto.UpdateProfileRequest;
import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.AccountExportService;
import com.jobagentic.service.AuditLog;
import com.jobagentic.service.EmailChangeService;
import com.jobagentic.service.JWTService;
import com.jobagentic.service.PasswordService;
import com.jobagentic.service.ResumeCorpusStore;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The account page's API: read the signed-in profile, rename it, change its
 * password, and delete it. Every route is authenticated and always acts on the
 * caller's own row — the email comes from the token, never from the request body.
 */
@RestController
@RequestMapping("/api/auth")
public class AccountController {

    private final UserRepository userRepository;
    private final PasswordService passwordService;
    private final JWTService jwtService;
    private final AuditLog auditLog;
    private final ResumeCorpusStore resumeCorpusStore;
    private final EmailChangeService emailChangeService;
    private final AccountExportService accountExportService;

    public AccountController(UserRepository userRepository,
                             PasswordService passwordService,
                             JWTService jwtService,
                             AuditLog auditLog,
                             ResumeCorpusStore resumeCorpusStore,
                             EmailChangeService emailChangeService,
                             AccountExportService accountExportService) {
        this.userRepository = userRepository;
        this.passwordService = passwordService;
        this.jwtService = jwtService;
        this.auditLog = auditLog;
        this.resumeCorpusStore = resumeCorpusStore;
        this.emailChangeService = emailChangeService;
        this.accountExportService = accountExportService;
    }

    @GetMapping("/me")
    @Transactional(readOnly = true)
    public ResponseEntity<?> me(Authentication authentication) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        return ResponseEntity.ok(profile(user));
    }

    /**
     * Everything held about the signed-in account, as a download. The response
     * is built from the caller's id only, and the browser is told not to cache
     * it: this is the most personal document the service produces.
     */
    @GetMapping("/account/export")
    @Transactional(readOnly = true)
    public ResponseEntity<?> exportAccount(Authentication authentication) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }

        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"pelagic-account-" + LocalDate.now() + ".json\"")
            .cacheControl(CacheControl.noStore())
            .contentType(MediaType.APPLICATION_JSON)
            .body(accountExportService.export(user));
    }

    @PutMapping("/profile")
    @Transactional
    public ResponseEntity<?> updateProfile(Authentication authentication,
                                           @Valid @RequestBody UpdateProfileRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }

        user.setName(request.getName().trim());
        userRepository.save(user);

        return ResponseEntity.ok(profile(user));
    }

    @PostMapping("/password")
    @Transactional
    public ResponseEntity<?> changePassword(Authentication authentication,
                                            @Valid @RequestBody ChangePasswordRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }

        if (user.getPasswordHash() == null) {
            return ResponseEntity.badRequest().body(error(HttpStatus.BAD_REQUEST,
                "No password on this account",
                "This account signs in with " + providerLabel(user)
                    + ", so there is no password to change."));
        }

        if (!passwordService.matches(user, request.getCurrentPassword())) {
            return ResponseEntity.badRequest().body(error(HttpStatus.BAD_REQUEST,
                "Incorrect password", "Your current password is incorrect."));
        }

        if (passwordService.matches(user, request.getNewPassword())) {
            return ResponseEntity.badRequest().body(error(HttpStatus.BAD_REQUEST,
                "Password unchanged", "The new password must differ from the current one."));
        }

        passwordService.replace(user, request.getNewPassword());
        auditLog.passwordChanged(user.getId(), "current-password", null);

        // A fresh token, because that call just retired the one this request
        // arrived on. Without it, changing your own password would sign you out of
        // the browser you changed it from — and the change would look broken.
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message", "Password updated. Every other session has been signed out.");
        body.put("token", jwtService.generateToken(user));

        return ResponseEntity.ok(body);
    }

    @PostMapping("/email/change")
    @Transactional
    public ResponseEntity<?> requestEmailChange(Authentication authentication,
                                                @Valid @RequestBody RequestEmailChangeRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        try {
            String pending = emailChangeService.request(user, request.getNewEmail());
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("message", "A code is on its way to " + pending
                + ". Your current address still works until you confirm it.");
            body.put("pendingEmail", pending);
            return ResponseEntity.ok(body);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(error(HttpStatus.BAD_REQUEST,
                "Email change not started", e.getMessage()));
        }
    }

    @PostMapping("/email/change/confirm")
    @Transactional
    public ResponseEntity<?> confirmEmailChange(Authentication authentication,
                                                @Valid @RequestBody ConfirmEmailChangeRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        try {
            User updated = emailChangeService.confirm(user, request.getCode());
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("message", "Email changed. Every other session has been signed out.");
            body.put("token", jwtService.generateToken(updated));
            body.put("profile", profile(updated));
            return ResponseEntity.ok(body);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(error(HttpStatus.BAD_REQUEST,
                "Email not changed", e.getMessage()));
        }
    }

    @DeleteMapping("/email/change")
    @Transactional
    public ResponseEntity<?> cancelEmailChange(Authentication authentication) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }
        try {
            emailChangeService.cancel(user);
            return ResponseEntity.ok(Map.of("message", "Pending email change cancelled."));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(error(HttpStatus.BAD_REQUEST,
                "Email change not cancelled", e.getMessage()));
        }
    }

    @DeleteMapping("/account")
    @Transactional
    public ResponseEntity<?> deleteAccount(Authentication authentication,
                                           @Valid @RequestBody DeleteAccountRequest request) {
        User user = currentUser(authentication);
        if (user == null) {
            return sessionGone();
        }

        if (!user.getEmail().equalsIgnoreCase(request.getEmail().trim())) {
            return ResponseEntity.badRequest().body(error(HttpStatus.BAD_REQUEST,
                "Email does not match",
                "The email you typed does not match this account."));
        }

        if (user.getPasswordHash() != null) {
            if (request.getPassword() == null || request.getPassword().isBlank()) {
                return ResponseEntity.badRequest().body(error(HttpStatus.BAD_REQUEST,
                    "Password required", "Enter your password to delete this account."));
            }
            if (!passwordService.matches(user, request.getPassword())) {
                return ResponseEntity.badRequest().body(error(HttpStatus.BAD_REQUEST,
                    "Incorrect password", "Your password is incorrect."));
            }
        }

        userRepository.delete(user);
        // The corpus stores only a one-way hash of the account, never the
        // email. Deleting files whose names carry that hash is exact and does
        // not require decrypting every other sample.
        resumeCorpusStore.deleteBySubjectHash(ResumeCorpusStore.subjectHash(user.getEmail()));
        auditLog.accountDeleted(user.getId());

        return ResponseEntity.ok(Map.of("message", "Account deleted."));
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

    private ProfileResponse profile(User user) {
        return ProfileResponse.builder()
            .id(user.getId())
            .email(user.getEmail())
            .name(user.getName() == null ? "" : user.getName())
            .emailVerified(user.isEmailVerified())
            .pendingEmail(user.getPendingEmail())
            .provider(user.getProvider() == null ? "LOCAL" : user.getProvider())
            .passwordLogin(user.getPasswordHash() != null)
            .createdAt(user.getCreatedAt())
            .lastLoginAt(user.getLastLoginAt())
            .termsVersion(user.getTermsVersion())
            .termsAcceptedAt(user.getTermsAcceptedAt())
            .build();
    }

    private String providerLabel(User user) {
        String provider = user.getProvider() == null ? "" : user.getProvider();
        return switch (provider.toUpperCase()) {
            case "GOOGLE" -> "Google";
            case "GITHUB" -> "GitHub";
            default -> "a social provider";
        };
    }

    private ErrorResponse error(HttpStatus status, String error, String message) {
        return ErrorResponse.builder()
            .error(error)
            .message(message)
            .status(status.value())
            .build();
    }
}
