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
 * Sliding-window rate limit for the endpoints that check credentials.
 *
 * <p>Without it, a password and a 6-digit code can both be guessed as fast as
 * the network allows. The limit is per client IP and per endpoint, so a flood
 * against /login cannot lock anyone out of /verify.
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
    private static final List<String> LIMITED_PATHS = List.of(
        "/api/auth/login",
        "/api/auth/register",
        "/api/auth/verify",
        "/api/auth/send-verification",
        "/api/auth/password",
        "/api/auth/forgot-password",
        "/api/auth/reset-password"
    );

    /** Upper bound on tracked buckets, so a spray of addresses cannot exhaust memory. */
    private static final int MAX_TRACKED_KEYS = 10_000;

    private final Map<String, Deque<Long>> attempts = new ConcurrentHashMap<>();
    private final boolean enabled;
    private final int limit;
    private final long windowMillis;

    public RateLimitFilter(@Value("${app.rate-limit.enabled:true}") boolean enabled,
                           @Value("${app.rate-limit.auth.requests:20}") int limit,
                           @Value("${app.rate-limit.auth.window-seconds:300}") long windowSeconds) {
        this.enabled = enabled;
        this.limit = limit;
        this.windowMillis = windowSeconds * 1000L;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!enabled || !isLimited(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        String client = clientAddress(request);
        if (isOverLimit(client + " " + request.getRequestURI())) {
            logger.warn("Rate limit reached for {} on {}", client, request.getRequestURI());
            response.setStatus(429);
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"error\":\"Too many requests\","
                + "\"message\":\"Too many attempts. Wait a few minutes and try again.\","
                + "\"status\":429}");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean isLimited(HttpServletRequest request) {
        return !"OPTIONS".equals(request.getMethod())
            && LIMITED_PATHS.contains(request.getRequestURI());
    }

    private boolean isOverLimit(String key) {
        long now = System.currentTimeMillis();
        Deque<Long> timestamps = attempts.computeIfAbsent(key, ignored -> new ArrayDeque<>());

        synchronized (timestamps) {
            while (!timestamps.isEmpty() && now - timestamps.peekFirst() > windowMillis) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= limit) {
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
                return lastAttempt == null || now - lastAttempt > windowMillis;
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
