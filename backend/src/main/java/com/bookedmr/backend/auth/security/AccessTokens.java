package com.bookedmr.backend.auth.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import com.bookedmr.backend.auth.entity.AuthSession;
import com.bookedmr.backend.auth.repository.AuthSessionRepository;
import com.bookedmr.backend.auth.service.AuthFailure;

@Component
public class AccessTokens implements JwtDecoder {
    private static final String ISSUER = "bookedmr";
    private static final String AUDIENCE = "bookedmr-api";
    private final Clock clock;
    private final AuthSessionRepository sessions;
    private final JwtEncoder encoder;
    private final JwtDecoder decoder;

    public AccessTokens(@Value("${bookedmr.security.jwt.key:}") String key,
            Clock clock, AuthSessionRepository sessions) {
        this.clock = clock;
        this.sessions = sessions;
        if (key.isBlank()) {
            // Health and offline tooling can start without provisioning a signing key.
            encoder = null;
            decoder = null;
            return;
        }
        byte[] bytes = Base64.getDecoder().decode(key);
        if (bytes.length < 32) throw new IllegalStateException("Invalid JWT key configuration");
        var secret = new SecretKeySpec(bytes, "HmacSHA256");
        encoder = NimbusJwtEncoder.withSecretKey(secret).algorithm(MacAlgorithm.HS256).build();
        var verifier = NimbusJwtDecoder.withSecretKey(secret).macAlgorithm(MacAlgorithm.HS256).build();
        var timestamps = new JwtTimestampValidator(Duration.ZERO);
        timestamps.setClock(clock);
        timestamps.setAllowEmptyExpiryClaim(false);
        verifier.setJwtValidator(timestamps);
        decoder = verifier;
    }

    public void requireConfigured() {
        if (encoder == null) throw new AuthFailure(AuthFailure.Code.UNAVAILABLE);
    }

    public Jwt issue(AuthSession session) {
        requireConfigured();
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        Instant expires = session.getExpiresAt().truncatedTo(ChronoUnit.SECONDS);
        if (expires.isAfter(now.plusSeconds(900))) expires = now.plusSeconds(900);
        if (!expires.isAfter(now) || !session.isActive(clock.instant())) {
            throw new IllegalStateException("Session expired during issuance");
        }
        var claims = JwtClaimsSet.builder().issuer(ISSUER).audience(List.of(AUDIENCE))
                .subject(session.getUserId().toString()).claim("sid", session.getId().toString())
                .issuedAt(now).expiresAt(expires).id(UUID.randomUUID().toString()).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims));
    }

    @Override
    public Jwt decode(String token) {
        if (decoder == null) throw new BadJwtException("Unavailable");
        Jwt jwt = decoder.decode(token);
        Instant now = clock.instant();
        if (!ISSUER.equals(jwt.getClaimAsString("iss")) || !List.of(AUDIENCE).equals(jwt.getAudience())
                || jwt.getIssuedAt() == null || jwt.getIssuedAt().isAfter(now)
                || !now.isBefore(jwt.getExpiresAt())
                || jwt.getExpiresAt().isAfter(jwt.getIssuedAt().plusSeconds(900))) {
            throw new BadJwtException("Invalid claims");
        }
        return jwt;
    }

    public JwtAuthenticationToken authenticate(Jwt jwt) {
        Long userId;
        UUID sessionId;
        try {
            userId = Long.valueOf(jwt.getSubject());
            sessionId = UUID.fromString(jwt.getClaimAsString("sid"));
        } catch (IllegalArgumentException | NullPointerException malformed) {
            throw new BadCredentialsException("Invalid claims");
        }
        var role = sessions.liveRole(sessionId, userId, clock.instant(), jwt.getExpiresAt())
                .orElseThrow(() -> new BadCredentialsException("Inactive session"));
        return new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_" + role.name())));
    }
}
