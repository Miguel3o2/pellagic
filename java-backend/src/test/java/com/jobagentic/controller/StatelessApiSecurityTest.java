package com.jobagentic.controller;

import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.JWTService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The API authenticates from the Authorization header, and from nothing else.
 *
 * <p>This is worth its own test because the failure is invisible from the
 * frontend. A session left behind by a token-authenticated call will happily
 * authenticate the next one on its own, and the browser looks signed in for all
 * the right reasons and one wrong one. Worse, that session outlives the token it
 * was born from: a password change retires tokens by bumping the account's token
 * generation, and a session that never carried a token has no generation to
 * compare, so it survives the change that was supposed to end it.
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class StatelessApiSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JWTService jwtService;

    @Test
    void anAuthenticatedApiCallCreatesNoSession() throws Exception {
        User user = userRepository.save(User.builder()
            .email("no-session@example.com")
            .provider("LOCAL")
            .emailVerified(true)
            .build());

        MvcResult result = mockMvc.perform(get("/api/auth/me")
                .header("Authorization", "Bearer " + jwtService.generateToken(user)))
            .andExpect(status().isOk())
            .andReturn();

        assertNull(result.getRequest().getSession(false),
            "a stateless API call must not create a session that could authenticate a later one");
    }

    /**
     * The session in this test is not a contrived one: it is the same shape
     * Spring's own {@code HttpSessionSecurityContextRepository} writes, and it is
     * what used to be left behind by any authenticated call.
     */
    @Test
    void aSessionCarryingAnAuthenticationCannotStandInForAToken() throws Exception {
        User user = userRepository.save(User.builder()
            .email("session-not-token@example.com")
            .provider("LOCAL")
            .emailVerified(true)
            .build());

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(
            user.getEmail(), null, List.of()));

        MockHttpSession session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);

        mockMvc.perform(get("/api/auth/me").session(session))
            .andExpect(status().isUnauthorized());
    }

    /** And the token still works on its own, so the refusal above is about the session. */
    @Test
    void theSameAccountIsReachableWithItsToken() throws Exception {
        User user = userRepository.save(User.builder()
            .email("token-still-works@example.com")
            .provider("LOCAL")
            .emailVerified(true)
            .build());

        MvcResult result = mockMvc.perform(get("/api/auth/me")
                .header("Authorization", "Bearer " + jwtService.generateToken(user)))
            .andExpect(status().isOk())
            .andReturn();

        assertNotNull(result.getResponse().getContentAsString());
    }
}
