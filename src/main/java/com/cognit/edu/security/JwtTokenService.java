package com.cognit.edu.security;

import com.cognit.edu.master.MasterUser;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Service;

@Service
public class JwtTokenService {

    private final JwtEncoder encoder;
    private final String issuer;
    private final String audience;
    private final Duration lifetime;

    public JwtTokenService(
            JwtEncoder encoder,
            @Value("${app.security.jwt.issuer}") String issuer,
            @Value("${app.security.jwt.audience}") String audience,
            @Value("${app.security.jwt.lifetime:PT15M}") Duration lifetime) {
        if (issuer.isBlank() || audience.isBlank() || lifetime.isZero() || lifetime.isNegative()) {
            throw new IllegalArgumentException("JWT issuer, audience, and lifetime must be valid");
        }
        this.encoder = encoder;
        this.issuer = issuer;
        this.audience = audience;
        this.lifetime = lifetime;
    }

    public IssuedToken issue(MasterUser user) {
        Instant issuedAt = Instant.now();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .audience(List.of(audience))
                .subject(user.getId().toString())
                .claim("email", user.getEmail())
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(lifetime))
                .claim("roles", List.of(user.getRole().name()));

        if (user.getNetwork() != null) {
            claims.claim("network_id", user.getNetwork().getId().toString());
        }
        if (user.getTenant() != null) {
            claims.claim("tenant_id", user.getTenant().getSchemaName());
        }

        String token = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(),
                claims.build())).getTokenValue();
        return new IssuedToken(token, lifetime);
    }

    public record IssuedToken(String value, Duration lifetime) {
    }
}
