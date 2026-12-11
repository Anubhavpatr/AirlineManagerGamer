package com.airlinemanager.auth.adapter.out.security;

import com.airlinemanager.auth.application.port.out.AccessTokenIssuer;
import com.airlinemanager.auth.domain.model.UserAccount;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

/**
 * HS256 JWT (pinned: other services verify with HS256, so the algorithm must not depend on the
 * secret's length): {@code sub} = userId, {@code preferred_username}, {@code iss}, {@code iat}, {@code exp}.
 * Move to asymmetric keys + JWKS before production (ARCHITECTURE.md section 8).
 */
public class JwtAccessTokenIssuer implements AccessTokenIssuer {

    private final SecretKey signingKey;
    private final String issuer;
    private final Duration ttl;
    private final Clock clock;

    public JwtAccessTokenIssuer(String secret, String issuer, Duration ttl, Clock clock) {
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.issuer = issuer;
        this.ttl = ttl;
        this.clock = clock;
    }

    @Override
    public String issueFor(UserAccount account) {
        Instant now = clock.instant();
        return Jwts.builder()
                .subject(account.id().toString())
                .claim("preferred_username", account.username().value())
                .issuer(issuer)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(ttl)))
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }
}
