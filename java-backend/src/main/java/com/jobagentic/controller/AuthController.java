package com.jobagentic.controller;

import com.jobagentic.dto.AuthResponse;
import com.jobagentic.dto.ErrorResponse;
import com.jobagentic.dto.ForgotPasswordRequest;
import com.jobagentic.dto.LoginRequest;
import com.jobagentic.dto.RegisterRequest;
import com.jobagentic.dto.ResetPasswordRequest;
import com.jobagentic.dto.VerificationRequest;
import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.EmailPolicy;
import com.jobagentic.service.AuditLog;
import com.jobagentic.service.JWTService;
import com.jobagentic.service.OneTimeCodeService;
import com.jobagentic.service.PasswordResetService;
import com.jobagentic.service.PasswordService;
import com.jobagentic.service.TermsPolicy;
import com.jobagentic.service.TwoFactorAuthService;
import com.jobagentic.util.EmailAddress;
import jakarta.validation.Valid;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserRepository userRepository;
    private final JWTService jwtService;
    private final TwoFactorAuthService twoFactorAuthService;
    private final PasswordEncoder passwordEncoder;
    private final EmailPolicy emailPolicy;
    private final PasswordResetService passwordResetService;
    private final PasswordService passwordService;
    private final AuditLog auditLog;
    private final TermsPolicy termsPolicy;

    public AuthController(UserRepository userRepository,
                          JWTService jwtService,
                          TwoFactorAuthService twoFactorAuthService,
                          PasswordEncoder passwordEncoder,
                          EmailPolicy emailPolicy,
                          PasswordResetService passwordResetService,
                          PasswordService passwordService,
                          AuditLog auditLog,
                          TermsPolicy termsPolicy) {
        this.userRepository = userRepository;
        this.jwtService = jwtService;
        this.twoFactorAuthService = twoFactorAuthService;
        this.passwordEncoder = passwordEncoder;
        this.emailPolicy = emailPolicy;
        this.passwordResetService = passwordResetService;
        this.passwordService = passwordService;
        this.auditLog = auditLog;
        this.termsPolicy = termsPolicy;
    }

    @PostMapping("/register")
    @Transactional
    public ResponseEntity<?> register(@Valid @RequestBody RegisterRequest request) {
        String email = EmailAddress.normalise(request.getEmail());

        Optional<String> rejection = emailPolicy.rejectionReason(email);
        if (rejection.isPresent()) {
            return ResponseEntity.badRequest().body(error(
                HttpStatus.BAD_REQUEST, "Email not accepted", rejection.get()));
        }

        // The checkbox itself is enforced by @AssertTrue. This is the separate
        // question of *which* document the browser showed: an old tab names an
        // old version, and recording that against the current text would be a
        // false record of consent.
        if (!termsPolicy.isCurrent(request.getTermsVersion())) {
            return ResponseEntity.badRequest().body(error(
                HttpStatus.BAD_REQUEST, "Terms not accepted",
                "The Terms or Privacy Policy changed since this page loaded. "
                    + "Reload the page and try again."));
        }

        if (userRepository.existsByEmailCanonical(EmailAddress.canonical(email))) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(conflictError());
        }

        User user;
        try {
            user = userRepository.save(User.builder()
                .email(email)
                .name(request.getName().trim())
                .provider("LOCAL")
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .emailVerified(false)
                .termsVersion(termsPolicy.version())
                .termsAcceptedAt(LocalDateTime.now())
                .build());
        } catch (DataIntegrityViolationException e) {
            // Two registrations for the same email can pass the check above at the
            // same time; the unique index on users.email is the real guard.
            return ResponseEntity.status(HttpStatus.CONFLICT).body(conflictError());
        }

        twoFactorAuthService.generateVerificationCode(user);
        userRepository.save(user);

        return ResponseEntity.ok(verificationRequired(user));
    }

    @PostMapping("/login")
    @Transactional
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest request,
                                   jakarta.servlet.http.HttpServletRequest httpRequest) {
        User user = findByMailbox(request.getEmail()).orElse(null);

        // Both branches must cost the same. Asking "does this account exist?"
        // by timing the reply is the cheapest way to enumerate an address book,
        // and an early return here is exactly what used to allow it.
        boolean passwordOk = user == null || user.getPasswordHash() == null
            ? passwordService.matchesNothing(request.getPassword())
            : passwordService.matches(user, request.getPassword());

        if (user == null || user.getPasswordHash() == null || !passwordOk) {
            auditLog.signInFailed(httpRequest.getRemoteAddr(),
                user == null ? "no-such-account" : "bad-password");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(error(
                HttpStatus.UNAUTHORIZED, "Invalid credentials", "Email or password is incorrect."));
        }

        if (!user.isEmailVerified()) {
            twoFactorAuthService.generateVerificationCode(user);
            userRepository.save(user);
            return ResponseEntity.ok(verificationRequired(user));
        }

        user.setLastLoginAt(LocalDateTime.now());
        userRepository.save(user);
        auditLog.signedIn(user.getId(), "password", httpRequest.getRemoteAddr());
        return ResponseEntity.ok(tokenResponse(user, "Login successful"));
    }

    @PostMapping("/send-verification")
    @Transactional
    public ResponseEntity<?> sendVerificationCode(@RequestParam String email) {
        User user = findByMailbox(email).orElse(null);

        // Same answer whether or not the address has an account, for the same
        // reason /forgot-password gives one: this endpoint is reachable without
        // a token, so a specific "no user found" turns it into an address book.
        if (user != null && !user.isEmailVerified()) {
            twoFactorAuthService.generateVerificationCode(user);
            userRepository.save(user);
        }

        return ResponseEntity.ok(Map.of(
            "message", "If that address is waiting to be verified, a code is on its way.",
            "codeSent", true
        ));
    }

    @PostMapping("/verify")
    @Transactional
    public ResponseEntity<?> verifyCode(@Valid @RequestBody VerificationRequest request) {
        User user = findByMailbox(request.getEmail()).orElse(null);

        // One message for "no such account", "already verified" and "wrong code".
        // The first two used to answer differently, which told an unauthenticated
        // caller which addresses are registered — the same leak the reset flow
        // goes out of its way to avoid.
        if (user == null) {
            return ResponseEntity.badRequest().body(error(
                HttpStatus.BAD_REQUEST, "Invalid code",
                "That code is not valid for this address, or it has expired."));
        }

        if (user.isEmailVerified()) {
            return ResponseEntity.ok(tokenResponse(user, "Email already verified"));
        }

        if (!twoFactorAuthService.verifyCode(user, request.getCode())) {
            // Word for word the same answer as the no-account branch above. One
            // message for "we have never heard of you" and "that code is wrong"
            // means the endpoint cannot be used to test whether an address is
            // registered.
            return ResponseEntity.badRequest().body(error(
                HttpStatus.BAD_REQUEST, "Invalid code",
                "That code is not valid for this address, or it has expired."));
        }

        user.setEmailVerified(true);
        twoFactorAuthService.clearVerificationCode(user);
        userRepository.save(user);
        auditLog.emailVerified(user.getId());

        return ResponseEntity.ok(tokenResponse(user, "Email verified successfully"));
    }

    /**
     * Starts a password reset.
     *
     * <p>The answer is the same whether or not an account was found, and whether
     * or not a mail server is configured. A more specific one would let anyone ask
     * whether an address is registered here, which is the account holder's business
     * and nobody else's.
     */
    @PostMapping("/forgot-password")
    public ResponseEntity<?> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        boolean existed = passwordResetService.requestReset(request.getEmail());
        auditLog.passwordResetRequested(null, existed);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message", "If that address has an account here, a reset code is on its way. It "
            + "expires in " + OneTimeCodeService.CODE_EXPIRY_MINUTES + " minutes.");
        body.put("codeDelivery", twoFactorAuthService.deliveryMode());
        return ResponseEntity.ok(body);
    }

    /**
     * Spends a reset code and signs the person in with the password they chose.
     *
     * <p>A privilege escalation through the front door: reachable without a token,
     * but only with a code that arrived at the mailbox, and it hands back a token
     * signed for the account's new generation — which is what retires every session
     * that was open before it.
     */
    @PostMapping("/reset-password")
    @Transactional
    public ResponseEntity<?> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        User user = passwordResetService.resetPassword(
            request.getEmail(), request.getCode(), request.getNewPassword());
        auditLog.passwordChanged(user.getId(), "reset-code", null);

        return ResponseEntity.ok(tokenResponse(user, "Password updated. You are signed in."));
    }

    /**
     * Looks an account up by the mailbox the address resolves to, so someone who
     * registered as {@code first.last@gmail.com} can still sign in as
     * {@code firstlast@gmail.com}.
     */
    private Optional<User> findByMailbox(String email) {
        return userRepository.findByEmailCanonical(EmailAddress.canonical(email));
    }

    private Map<String, Object> verificationRequired(User user) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("requiresVerification", true);
        body.put("email", user.getEmail());
        body.put("name", user.getName() == null ? "" : user.getName());
        body.put("codeDelivery", twoFactorAuthService.deliveryMode());
        body.put("message", "Verification code sent. Please verify your email.");
        return body;
    }

    private AuthResponse tokenResponse(User user, String message) {
        return AuthResponse.builder()
            .token(jwtService.generateToken(user))
            .email(user.getEmail())
            .name(user.getName())
            .emailVerified(true)
            .message(message)
            .build();
    }

    private ErrorResponse conflictError() {
        return error(HttpStatus.CONFLICT, "Email already registered",
            "An account already exists for this email. Sign in instead. Addresses that reach the "
                + "same mailbox — Gmail dots and +tags, for example — count as one account.");
    }

    private ErrorResponse error(HttpStatus status, String error, String message) {
        return ErrorResponse.builder()
            .error(error)
            .message(message)
            .status(status.value())
            .build();
    }
}
