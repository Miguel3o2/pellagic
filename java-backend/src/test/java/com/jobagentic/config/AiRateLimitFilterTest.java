package com.jobagentic.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provider-backed endpoints have their own budget, separate from credential
 * checks. This test drives the filter directly so it does not depend on the
 * security chain or on a real AI provider.
 */
class AiRateLimitFilterTest {

    @Test
    @DisplayName("AI endpoints are limited after the configured allowance")
    void aiRequestsAreLimited() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(true, 100, 60, 1, 60, 100, 60);

        MockHttpServletRequest first = request("/api/edit-resume");
        MockHttpServletResponse firstResponse = new MockHttpServletResponse();
        filter.doFilter(first, firstResponse, new MockFilterChain());
        assertThat(firstResponse.getStatus()).isEqualTo(200);

        MockHttpServletRequest second = request("/api/edit-resume");
        MockHttpServletResponse secondResponse = new MockHttpServletResponse();
        filter.doFilter(second, secondResponse, new MockFilterChain());
        assertThat(secondResponse.getStatus()).isEqualTo(429);
    }

    @Test
    @DisplayName("the AI allowance does not consume the credential allowance")
    void authAndAiHaveSeparateBuckets() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(true, 1, 60, 1, 60, 100, 60);

        MockHttpServletResponse ai = new MockHttpServletResponse();
        filter.doFilter(request("/api/improve-suggestions"), ai, new MockFilterChain());
        assertThat(ai.getStatus()).isEqualTo(200);

        MockHttpServletResponse login = new MockHttpServletResponse();
        filter.doFilter(request("/api/auth/login"), login, new MockFilterChain());
        assertThat(login.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("scoring and feedback have their own budget, separate from provider calls")
    void scoringAndFeedbackAreLimitedSeparately() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(true, 100, 60, 100, 60, 1, 60);

        MockHttpServletResponse scoring = new MockHttpServletResponse();
        filter.doFilter(request("/api/evaluate"), scoring, new MockFilterChain());
        assertThat(scoring.getStatus()).isEqualTo(200);

        MockHttpServletResponse secondScoring = new MockHttpServletResponse();
        filter.doFilter(request("/api/evaluate"), secondScoring, new MockFilterChain());
        assertThat(secondScoring.getStatus()).isEqualTo(429);

        // The scoring bucket is exhausted, but the feedback bucket is untouched.
        MockHttpServletResponse feedback = new MockHttpServletResponse();
        filter.doFilter(request("/api/edit-resume/feedback"), feedback, new MockFilterChain());
        assertThat(feedback.getStatus()).isEqualTo(200);
    }

    private MockHttpServletRequest request(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setRemoteAddr("203.0.113.9");
        return request;
    }
}
