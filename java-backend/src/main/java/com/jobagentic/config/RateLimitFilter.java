package com.jobagentic.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sliding-window rate limit for the endpoints that check credentials and the
 * endpoints that spend money at a model provider.
 *
 * <p>Without it, a password and a 6-digit code can both be guessed as fast as
 * the network allows. The limit is per client IP and per endpoint, so a flood
 * against /login cannot lock anyone out of /verify. The AI endpoints are
 * separate: a normal session can make several edits, but a script cannot turn
 * one account into an unbounded provider bill. The scoring and feedback routes
 * have their own bucket: scoring is local and free, but it is the CPU-heavy
 * path, and feedback is a write into research storage.
 *
 * <p>State is in memory, which is the right trade for a single instance and
 * deliberately not a claim about a cluster: behind several instances each one
 * counts separately. That is noted in the README rather than hidden here.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Logger logger = LoggerFactory.getLogger(RateLimitFilter.class);

    /**
     * Endpoints that verify a secret, plus the two that send one out. The reset
     * pair is limited for the second reason: a code can be guessed, and a mailbox
     * can be used as a free way to send someone mail they did not ask for.
     */
    private static final List<String> AUTH_PATHS = List.of(
        "/api/auth/login",
        "/api/auth/register",
        "/api/auth/verify",
        "/api/auth/send-verification",
        "/api/auth/password",
        "/api/auth/forgot-password",
        "/api/auth/reset-password",
        // An email change both sends mail and spends a six-digit code, so it
        // belongs in the same bucket as the other credential checks.
        "/api/auth/email/change",
        "/api/auth/email/change/confirm"
    );

    /**
     * The two routes that forward text to an optional provider. The local
     * deterministic editor is not here: it costs CPU, not a provider request,
     * and its input is already bounded by the request DTOs.
     */
    private static final List<String> AI_PATHS = List.of(
        "/api/edit-resume",
        "/api/improve-suggestions"
    );

    /**
     * Scoring and feedback. These do not call a paid provider, but they are the
     * expensive local work: a full evaluation parses and compares a document,
     * and feedback appends to the consented corpus. One browser session does
     * not need a hundred of either in an hour.
     */
    private static final List<String> WORK_PATHS = List.of(
        "/api/evaluate",
        "/api/evaluate/file",
        "/api/edit-resume/feedback"
    );

    /** Upper bound on tracked buckets, so a spray of addresses cannot exhaust memory. */
    private static final int MAX_TRACKED_KEYS = 10_000;

    private final Map<String, Deque<Long>> attempts = new ConcurrentHashMap<>();
    private final boolean enabled;
    private final Limit authLimit;
    private final Limit aiLimit;
    private final Limit workLimit;
    private final long maxWindowMillis;

    private record Limit(int requests, long windowMillis) {}

    public RateLimitFilter(@Value("${app.rate-limit.enabled:true}") boolean enabled,
                           @Value("${app.rate-limit.auth.requests:20}") int authRequests,
                           @Value("${app.rate-limit.auth.window-seconds:300}") long authWindowSeconds,
                           @Value("${app.rate-limit.ai.requests:30}") int aiRequests,
                           @Value("${app.rate-limit.ai.window-seconds:3600}") long aiWindowSeconds,
                           @Value("${app.rate-limit.work.requests:60}") int workRequests,
                           @Value("${app.rate-limit.work.window-seconds:3600}") long workWindowSeconds) {
        this.enabled = enabled;
        this.authLimit = new Limit(authRequests, authWindowSeconds * 1000L);
        this.aiLimit = new Limit(aiRequests, aiWindowSeconds * 1000L);
        this.workLimit = new Limit(workRequests, workWindowSeconds * 1000L);
        this.maxWindowMillis = Math.max(
            authLimit.windowMillis(), Math.max(aiLimit.windowMillis(), workLimit.windowMillis()));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        Limit limit = limitFor(request);
        if (!enabled || limit == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String client = clientAddress(request);
        if (isOverLimit(client + " " + request.getRequestURI(), limit)) {
            logger.warn("Rate limit reached for {} on {}", client, request.getRequestURI());
            response.setStatus(429);
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"error\":\"Too many requests\","
                + "\"message\":\"Too many requests. Wait a few minutes and try again.\","
                + "\"status\":429}");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private Limit limitFor(HttpServletRequest request) {
        if ("OPTIONS".equals(request.getMethod())) {
            return null;
        }
        String path = request.getRequestURI();
        if (AUTH_PATHS.contains(path)) {
            return authLimit;
        }
        if (AI_PATHS.contains(path)) {
            return aiLimit;
        }
        if (WORK_PATHS.contains(path)) {
            return workLimit;
        }
        return null;
    }

    private boolean isOverLimit(String key, Limit limit) {
        long now = System.currentTimeMillis();
        Deque<Long> timestamps = attempts.computeIfAbsent(key, ignored -> new ArrayDeque<>());

        synchronized (timestamps) {
            while (!timestamps.isEmpty() && now - timestamps.peekFirst() > limit.windowMillis()) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= limit.requests()) {
                return true;
            }
            timestamps.addLast(now);
        }

        if (attempts.size() > MAX_TRACKED_KEYS) {
            forgetIdleBuckets(now);
        }
        return false;
    }

    /** Drops buckets whose window has closed, so the map cannot grow without bound. */
    private void forgetIdleBuckets(long now) {
        attempts.entrySet().removeIf(entry -> {
            Deque<Long> timestamps = entry.getValue();
            synchronized (timestamps) {
                Long lastAttempt = timestamps.peekLast();
                return lastAttempt == null || now - lastAttempt > maxWindowMillis;
            }
        });
    }

    /**
     * The client's address.
     *
     * <p>{@code getRemoteAddr()} is already the forwarded address when
     * {@code server.forward-headers-strategy=framework} is set and the request
     * came through a trusted proxy, so this does not read {@code X-Forwarded-For}
     * itself — doing that would let any caller invent an address and dodge the
     * limit by rotating it.
     *
     * <p>The failure mode when the app is exposed directly but a proxy header is
     * honoured is the opposite: everyone shares one bucket. That is the safe
     * direction, and the README says so.
     */
    private String clientAddress(HttpServletRequest request) {
        String address = request.getRemoteAddr();
        return address == null ? "unknown" : address;
    }
}
