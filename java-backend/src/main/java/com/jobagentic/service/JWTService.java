package com.jobagentic.service;

import com.jobagentic.model.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

@Service
public class JWTService {

    @Value("${jwt.secret}")
    private String jwtSecret;

    @Value("${jwt.expiration}")
    private long jwtExpiration;

    private SecretKey getSigningKey() {
        return Keys.hmacShaKeyFor(jwtSecret.getBytes());
    }

    /**
     * Signs a token for an account.
     *
     * <p>Takes the whole {@link User} rather than its parts because three of them
     * have to agree — the id, the address, and the generation of tokens the account
     * currently accepts. A token carrying a stale generation is refused, so getting
     * the third one wrong would look like a broken sign-in rather than a security
     * decision, and it is not the kind of mistake worth leaving available.
     */
    public String generateToken(User user) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("userId", user.getId());
        claims.put("email", user.getEmail());
        claims.put("ver", user.getTokenVersion());

        return Jwts.builder()
            .setClaims(claims)
            .setSubject(user.getEmail())
            .setIssuedAt(new Date())
            .setExpiration(new Date(System.currentTimeMillis() + jwtExpiration))
            .signWith(getSigningKey())
            .compact();
    }

    /**
     * Parses a token, rejecting a forged signature, a malformed body and an
     * expired token alike — every one of them throws.
     */
    public Claims extractClaims(String token) {
        return Jwts.parserBuilder()
            .setSigningKey(getSigningKey())
            .build()
            .parseClaimsJws(token)
            .getBody();
    }

    /**
     * The generation of tokens an account accepts, as claimed by the token being
     * presented. Tokens signed before the claim existed carry nothing and read as
     * 0, which is what those accounts' rows say, so introducing it signed nobody
     * out.
     */
    public static int claimedVersion(Claims claims) {
        Integer version = claims.get("ver", Integer.class);
        return version == null ? 0 : version;
    }
}
