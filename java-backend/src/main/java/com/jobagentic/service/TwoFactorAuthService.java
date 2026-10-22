package com.jobagentic.service;

import com.jobagentic.model.User;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * The signup code: what confirms that a new address belongs to the person
 * claiming it.
 *
 * <p>The code itself, its hashing and its delivery belong to
 * {@link OneTimeCodeService}; what is left here is the part specific to signing
 * up — which columns hold the pending code, and what the email says.
 */
@Service
public class TwoFactorAuthService {

    private final OneTimeCodeService codes;

    public TwoFactorAuthService(OneTimeCodeService codes) {
        this.codes = codes;
    }

    /** "email" when SMTP is configured, otherwise "console". */
    public String deliveryMode() {
        return codes.deliveryMode();
    }

    /**
     * Issues a code and stores only a keyed hash of it. The plaintext is returned
     * so it can be delivered, and is never written to the database.
     */
    public String generateVerificationCode(User user) {
        String code = codes.newCode();

        user.setVerificationCode(codes.hash(code));
        user.setVerificationCodeExpiry(codes.expiryFromNow());

        codes.deliverCode(user, code,
            code + " is your Pelagic verification code",
            "Your Pelagic verification code is " + code + ".\n"
                + "\n"
                + "Enter it to confirm this address and finish creating your account. "
                + "The code expires in " + OneTimeCodeService.CODE_EXPIRY_MINUTES + " minutes.\n"
                + "\n"
                + "If you did not try to sign up, you can ignore this email. Without the "
                + "code nobody can create the account.");

        return code;
    }

    public boolean verifyCode(User user, String code) {
        if (user.getVerificationCodeExpiry() == null
                || user.getVerificationCodeExpiry().isBefore(LocalDateTime.now())) {
            return false;
        }

        return codes.matches(code, user.getVerificationCode());
    }

    public void clearVerificationCode(User user) {
        user.setVerificationCode(null);
        user.setVerificationCodeExpiry(null);
    }
}
