package com.jobagentic.controller;

import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.PasswordService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The API must not answer "is this address registered here?".
 *
 * <p>Two ways it used to. A login for an unknown address skipped bcrypt and
 * returned in about 12 ms while a real address spent 90 ms — a gap wide enough
 * to sort a list by, with no password guessed. And two unauthenticated endpoints
 * ("send me a code", "check this code") answered "User not found", which is the
 * same fact stated outright.
 *
 * <p>The timing test is not a flaky stopwatch comparison: it asserts that the
 * unknown-address path does the expensive work at all, which is the property
 * that was missing. If someone reintroduces the early return, the call becomes
 * free and this fails.
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class AuthEnumerationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private PasswordService passwordService;

    @Test
    void theUnknownAddressBranchStillHashes() {
        long start = System.nanoTime();
        assertFalse(passwordService.matchesNothing("whatever-they-tried"));
        long millis = (System.nanoTime() - start) / 1_000_000;

        // A bcrypt round at the configured cost is tens of milliseconds. A
        // short-circuit would be under one.
        assertTrue(millis >= 5,
            "the no-account branch returned in " + millis + " ms; it is not doing the hash");
    }

    @Test
    void loginTakesComparableTimeForKnownAndUnknownAddresses() throws Exception {
        userRepository.save(User.builder()
            .email("enum.known@example.com")
            .provider("LOCAL")
            .passwordHash(passwordEncoder.encode("correct-horse-battery"))
            .emailVerified(true)
            .build());

        long known = timeLogin("enum.known@example.com");
        long unknown = timeLogin("enum.definitely-not-registered@example.com");

        // Both must have paid the hashing cost. The absolute numbers vary with
        // the machine, so this compares them to each other with a wide tolerance
        // rather than asserting a fixed figure.
        long slower = Math.max(known, unknown);
        long faster = Math.max(1, Math.min(known, unknown));
        assertTrue(slower / faster < 6,
            "known=" + known + "ms unknown=" + unknown + "ms; the gap is an account oracle");
    }

    @Test
    void sendVerificationSaysTheSameThingForKnownAndUnknownAddresses() throws Exception {
        userRepository.save(User.builder()
            .email("enum.unverified@example.com")
            .provider("LOCAL")
            .passwordHash(passwordEncoder.encode("another-password-here"))
            .emailVerified(false)
            .build());

        String forKnown = bodyOf(sendVerification("enum.unverified@example.com"));
        String forUnknown = bodyOf(sendVerification("enum.never-existed@example.com"));

        assertEquals(forKnown, forUnknown,
            "the response differs, so the endpoint answers whether an address is registered");
    }

    @Test
    void verifyGivesTheSameAnswerForUnknownAddressAsForAWrongCode() throws Exception {
        userRepository.save(User.builder()
            .email("enum.wrongcode@example.com")
            .provider("LOCAL")
            .passwordHash(passwordEncoder.encode("another-password-here"))
            .emailVerified(false)
            .build());

        String wrongCode = bodyOf(verify("enum.wrongcode@example.com", "000000"));
        String unknownAddress = bodyOf(verify("enum.no-account@example.com", "000000"));

        assertEquals(wrongCode, unknownAddress,
            "the response distinguishes a registered address from an unregistered one");
    }

    private long timeLogin(String email) throws Exception {
        // Warm the path once; the first bcrypt call in a JVM is slower.
        login(email);
        long start = System.nanoTime();
        login(email);
        return (System.nanoTime() - start) / 1_000_000;
    }

    private void login(String email) throws Exception {
        mockMvc.perform(post("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\",\"password\":\"totally-wrong-password\"}"));
    }

    private MvcResult sendVerification(String email) throws Exception {
        return mockMvc.perform(post("/api/auth/send-verification?email=" + email))
            .andExpect(status().isOk())
            .andReturn();
    }

    private MvcResult verify(String email, String code) throws Exception {
        return mockMvc.perform(post("/api/auth/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"code\":\"" + code + "\"}"))
            .andReturn();
    }

    private String bodyOf(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString();
    }
}
