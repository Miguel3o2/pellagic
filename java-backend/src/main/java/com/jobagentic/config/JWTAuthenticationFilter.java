package com.jobagentic.config;

import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.JWTService;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;

/**
 * Turns a bearer token into an authenticated request, or leaves the request
 * anonymous.
 *
 * <p>A valid signature only says this server signed the token. It says nothing
 * about whether the account is still here, or whether the token has since been
 * retired — so the row is consulted as well, and the token's generation has to
 * match the account's. A password change bumps that generation, which is what
 * makes changing a password you think someone else has actually worth doing: the
 * token they are holding stops working on the next request rather than on some
 * later expiry.
 */
@Component
public class JWTAuthenticationFilter extends OncePerRequestFilter {

    @Autowired
    private JWTService jwtService;

    @Autowired
    private UserRepository userRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                   HttpServletResponse response,
                                   FilterChain filterChain) throws ServletException, IOException {

        final String authHeader = request.getHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        final String token = authHeader.substring(7);

        try {
            // One parse answers everything: expired, forged and malformed all
            // throw here, and none of them is worth a distinct response.
            Claims claims = jwtService.extractClaims(token);
            String userEmail = claims.getSubject();

            if (userEmail != null && SecurityContextHolder.getContext().getAuthentication() == null) {
                User user = userRepository.findByEmailIgnoreCase(userEmail).orElse(null);

                if (user != null && user.getTokenVersion() == JWTService.claimedVersion(claims)) {
                    UsernamePasswordAuthenticationToken authToken =
                        new UsernamePasswordAuthenticationToken(userEmail, null, new ArrayList<>());
                    authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(authToken);
                }
            }
        } catch (Exception e) {
            // Continue without authentication and let the endpoint's rule decide.
        }

        filterChain.doFilter(request, response);
    }
}
