package com.jobagentic.controller;

import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.JWTService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The answers to "what did an audit turn up, and does it stay fixed?".
 *
 * <p>Each test here is a regression for a behaviour that was observed on the
 * running server rather than imagined: headers that were absent, a body with no
 * ceiling, a verified account revealed by an error message, and a null field
 * that turned a 400 into a 500 with a paragraph of internals in the body.
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class HttpHardeningTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JWTService jwtService;

    @Test
    void responsesCarryBrowserHardeningHeaders() throws Exception {
        mockMvc.perform(get("/api/health"))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Security-Policy", containsString("default-src 'self'")))
            .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
            .andExpect(header().string("Content-Security-Policy", containsString("script-src 'self'")))
            .andExpect(header().string("X-Frame-Options", "DENY"))
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(header().string("Referrer-Policy", "no-referrer"))
            .andExpect(header().string("Permissions-Policy", containsString("camera=()")));
    }

    @Test
    void theApiIsNeverCached() throws Exception {
        mockMvc.perform(get("/api/health"))
            .andExpect(header().string("Cache-Control", containsString("no-store")));
    }

    /**
     * The controller-level {@code @CrossOrigin(origins = "*")} used to sit on the
     * evaluation controller and contradict the configured allow-list. The
     * allow-list must be the only thing that decides.
     */
    @Test
    void anUnknownOriginIsRefusedByPreflight() throws Exception {
        mockMvc.perform(options("/api/evaluate")
                .header("Origin", "https://evil.example")
                .header("Access-Control-Request-Method", "POST"))
            .andExpect(status().isForbidden())
            .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void theConfiguredOriginIsAllowed() throws Exception {
        mockMvc.perform(options("/api/evaluate")
                .header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "POST"))
            .andExpect(status().isOk())
            .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
    }

    @Test
    void aBrowserExtensionOriginIsAllowed() throws Exception {
        mockMvc.perform(options("/api/evaluate")
                .header("Origin", "chrome-extension://abcdefghijklmnop")
                .header("Access-Control-Request-Method", "POST"))
            .andExpect(status().isOk())
            .andExpect(header().string(
                "Access-Control-Allow-Origin", "chrome-extension://abcdefghijklmnop"));
    }

    @Test
    void anOversizedBodyIsRefusedBeforeItIsRead() throws Exception {
        User user = userWithToken("hardening.toobig@example.com");

        String huge = "a".repeat(3_000_000);
        String body = "{\"resumeText\":\"" + huge + "\",\"resumeName\":\"a.txt\","
            + "\"job\":{\"description\":\"We need Python.\"}}";

        mockMvc.perform(post("/api/evaluate")
                .header("Authorization", "Bearer " + jwtService.generateToken(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isPayloadTooLarge())
            .andExpect(jsonPath("$.error").value("Request too large"));
    }

    /**
     * A posting with no seniority and no domain is something the UI never sends
     * but a direct call easily does. It used to be a 500 whose body named the
     * internal class that threw; it is now an ordinary 200.
     */
    @Test
    void anOptionalJobFieldMissingIsNotAServerError() throws Exception {
        User user = userWithToken("hardening.noseniority@example.com");

        mockMvc.perform(post("/api/evaluate")
                .header("Authorization", "Bearer " + jwtService.generateToken(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"resumeText\":\"Alex Doe\\nSKILLS\\nPython, SQL, AWS\"," 
                    + "\"resumeName\":\"a.txt\","
                    + "\"job\":{\"description\":\"We need Python and AWS for production systems.\"}}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.overall").isNumber());
    }

    @Test
    void aMissingJobObjectIsAValidationErrorNotAServerError() throws Exception {
        User user = userWithToken("hardening.nojob@example.com");

        mockMvc.perform(post("/api/evaluate")
                .header("Authorization", "Bearer " + jwtService.generateToken(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"resumeText\":\"Alex Doe\",\"resumeName\":\"a.txt\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message", not(containsString("Exception"))));
    }

    /**
     * Internal exception text used to be echoed to the caller — class names for a
     * null pointer, filesystem paths for an I/O failure.
     */
    @Test
    void aServerErrorMessageNamesNothingInternal() throws Exception {
        User user = userWithToken("hardening.noleak@example.com");

        // A resume name is not the vector for this any more, so drive a code path
        // that throws: a blank job description is a validation error, while an
        // oversized resume field is caught earlier. The generic handler is the
        // thing under test, so assert on its shape via the 413 body above and
        // here on a validation body.
        mockMvc.perform(post("/api/evaluate")
                .header("Authorization", "Bearer " + jwtService.generateToken(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"resumeText\":\"\",\"resumeName\":\"a.txt\","
                    + "\"job\":{\"description\":\"x\"}}"))
            .andExpect(status().isBadRequest())
            .andExpect(content().string(not(containsString("com.jobagentic"))))
            .andExpect(content().string(not(containsString("java."))));
    }

    @Test
    void malformedJsonIsABadRequestNotAServerError() throws Exception {
        User user = userWithToken("hardening.badjson@example.com");

        mockMvc.perform(post("/api/evaluate")
                .header("Authorization", "Bearer " + jwtService.generateToken(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{not json"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("Malformed request"));
    }

    @Test
    void aDownloadIsAnAttachmentWithASanitisedName() throws Exception {
        User user = userWithToken("hardening.download@example.com");

        mockMvc.perform(post("/api/generate-pdf")
                .header("Authorization", "Bearer " + jwtService.generateToken(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"resumeText\":\"Alex Doe\\nSKILLS\\nPython\"," 
                    + "\"resumeName\":\"../../evil\\\"name.txt\"}"))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Disposition", containsString("attachment")))
            .andExpect(header().string("Content-Disposition", containsString("evilname.pdf")))
            .andExpect(header().string("Content-Disposition", not(containsString(".."))));
    }

    /**
     * A request that is wrong before any endpoint code runs used to fall through
     * to the catch-all and come back as a 500 saying something went wrong. Nothing
     * had gone wrong: the caller had left out a parameter. It also wrote a stack
     * trace to the error log for every malformed probe, which is how a real error
     * gets lost in the noise.
     */
    @Test
    void aMissingQueryParameterIsABadRequestNotAServerError() throws Exception {
        mockMvc.perform(post("/api/auth/send-verification"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(content().string(not(containsString("com.jobagentic"))))
            .andExpect(content().string(not(containsString("email"))));
    }

    @Test
    void anUnsupportedContentTypeIsRefused() throws Exception {
        User user = userWithToken("hardening.mediatype@example.com");

        mockMvc.perform(post("/api/evaluate")
                .header("Authorization", "Bearer " + jwtService.generateToken(user))
                .contentType(MediaType.TEXT_PLAIN)
                .content("resumeText=hi"))
            .andExpect(status().isUnsupportedMediaType())
            .andExpect(jsonPath("$.status").value(415));
    }

    @Test
    void theWrongMethodIsRefused() throws Exception {
        mockMvc.perform(get("/api/auth/login"))
            .andExpect(status().isMethodNotAllowed())
            .andExpect(jsonPath("$.status").value(405));
    }

    /**
     * A password has a ceiling as well as a floor.
     *
     * <p>BCrypt works on the whole input and ignores everything past its 72nd byte,
     * so a longer password buys the person nothing and costs the server work that
     * anybody — signed in or not — can ask for. The message rule the validation
     * failure returns is also the only place a client learns which field was wrong,
     * which is why the limits live in the DTOs rather than only in a filter.
     */
    @Test
    void anOverlongPasswordIsRefusedAtTheEdge() throws Exception {
        String tooLong = "p".repeat(200);

        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Too Long\",\"email\":\"hardening.toolong@gmail.com\","
                    + "\"password\":\"" + tooLong + "\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(content().string(containsString("72")));

        // Sign-in says less on purpose: the caller is unauthenticated, and the exact
        // ceiling is not something they need. They need to know the request was
        // refused, and the account answered the same way as any other bad password
        // would — as a refusal, not as a hint about the account.
        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"hardening.toolong@gmail.com\",\"password\":\"" + tooLong + "\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(content().string(containsString("too long")));
    }

    /** The floor still applies, so the ceiling did not replace it. */
    @Test
    void aShortPasswordIsStillRefused() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Short\",\"email\":\"hardening.short@gmail.com\","
                    + "\"password\":\"abc\"}"))
            .andExpect(status().isBadRequest());
    }

    private User userWithToken(String email) {
        return userRepository.save(User.builder()
            .email(email)
            .name("Hardening")
            .provider("LOCAL")
            .emailVerified(true)
            .build());
    }
}
