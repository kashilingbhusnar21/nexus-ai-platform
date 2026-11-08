package com.nexusai.platform.security;

import com.nexusai.platform.config.AuthProperties;
import com.nexusai.platform.config.JwtProperties;
import com.nexusai.platform.dto.TokenResponse;
import com.nexusai.platform.exception.SwUnauthorizedException;
import com.nexusai.platform.exception.SwValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.List;

/**
 * Mints signed HS256 JSON Web Tokens for the built-in demo credential store.
 *
 * <p>Credentials are never hardcoded: the operator supplies users through external configuration
 * ({@code auth.users}). Users with a blank username or password are ignored so that placeholder
 * entries (for example {@code ${DEMO_USER_USERNAME:}} in a profile file) stay disabled until real
 * values are provided.</p>
 */
@Service
public class JwtTokenService {

    private static final Logger log = LoggerFactory.getLogger(JwtTokenService.class);

    private static final String ROLES_CLAIM = "roles";
    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final String BEARER_TOKEN_TYPE = "Bearer";
    private static final long DEFAULT_EXPIRE_SECONDS = 86400L;

    private final JwtProperties jwtProperties;
    private final AuthProperties authProperties;

    public JwtTokenService(JwtProperties jwtProperties, AuthProperties authProperties) {
        this.jwtProperties = jwtProperties;
        this.authProperties = authProperties;
    }

    public TokenResponse issueToken(String username, String password) {
        AuthProperties.DemoUser user = authenticate(username, password);
        if (user == null) {
            // Never log the attempted username/password (see security rules).
            throw new SwUnauthorizedException("Invalid username or password");
        }
        String secret = jwtProperties.secret();
        if (!StringUtils.hasText(secret)) {
            throw new SwValidationException("JWT signing secret is not configured; set JWT_SECRET");
        }

        long expireSeconds = resolveExpireSeconds();
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plusSeconds(expireSeconds);
        List<String> roles = user.roles() == null ? List.of() : List.copyOf(user.roles());

        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .subject(user.username())
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .claim(ROLES_CLAIM, roles);
        if (StringUtils.hasText(jwtProperties.issuer())) {
            claims.issuer(jwtProperties.issuer());
        }
        if (StringUtils.hasText(jwtProperties.audience())) {
            claims.audience(List.of(jwtProperties.audience()));
        }

        JwtEncoder encoder = NimbusJwtEncoder.withSecretKey(signingKey(secret))
                .algorithm(MacAlgorithm.HS256)
                .build();
        String token = encoder
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims.build()))
                .getTokenValue();

        log.info("Issued JWT for subject={} roles={} expiresInSeconds={}", user.username(), roles, expireSeconds);
        return new TokenResponse(token, BEARER_TOKEN_TYPE, expireSeconds, user.username(), roles);
    }

    private AuthProperties.DemoUser authenticate(String username, String password) {
        if (!StringUtils.hasText(username) || password == null) {
            return null;
        }
        List<AuthProperties.DemoUser> users = authProperties == null ? null : authProperties.users();
        if (users == null || users.isEmpty()) {
            return null;
        }
        AuthProperties.DemoUser match = null;
        for (AuthProperties.DemoUser user : users) {
            if (user == null || !StringUtils.hasText(user.username()) || !StringUtils.hasText(user.password())) {
                continue;
            }
            if (constantTimeEquals(user.username(), username)) {
                match = user;
            }
        }
        if (match == null || !constantTimeEquals(match.password(), password)) {
            return null;
        }
        return match;
    }

    private boolean constantTimeEquals(String expected, String actual) {
        if (expected == null || actual == null) {
            return false;
        }
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8));
    }

    private long resolveExpireSeconds() {
        Long configured = jwtProperties.expireSeconds();
        return configured != null && configured > 0 ? configured : DEFAULT_EXPIRE_SECONDS;
    }

    private SecretKey signingKey(String secret) {
        return new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM);
    }
}
