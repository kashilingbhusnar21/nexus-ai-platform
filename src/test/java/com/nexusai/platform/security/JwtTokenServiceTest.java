package com.nexusai.platform.security;

import com.nexusai.platform.config.AuthProperties;
import com.nexusai.platform.config.JwtProperties;
import com.nexusai.platform.dto.TokenResponse;
import com.nexusai.platform.exception.SwUnauthorizedException;
import com.nexusai.platform.exception.SwValidationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtTokenServiceTest {

    private static final String SECRET = "test-secret-change-me-in-prod-0123456789ABCDEF";

    private static JwtProperties props(Long expireSeconds) {
        return new JwtProperties("test-issuer", "test-audience", SECRET, expireSeconds);
    }

    private static AuthProperties auth(String username, String password, List<String> roles) {
        return new AuthProperties(List.of(new AuthProperties.DemoUser(username, password, roles)));
    }

    @Test
    @DisplayName("issueToken returns a signed token for valid credentials")
    void issueTokenValidCredentials() {
        JwtTokenService service = new JwtTokenService(props(3600L),
                auth("alice", "p@ss", List.of("USER", "AI_OPERATOR")));

        TokenResponse response = service.issueToken("alice", "p@ss");

        assertNotNull(response.accessToken());
        assertFalse(response.accessToken().isBlank());
        assertEquals("Bearer", response.tokenType());
        assertEquals(3600L, response.expiresInSeconds());
        assertEquals("alice", response.subject());
        assertEquals(List.of("USER", "AI_OPERATOR"), response.roles());
    }

    @Test
    @DisplayName("issueToken rejects a wrong password")
    void issueTokenWrongPassword() {
        JwtTokenService service = new JwtTokenService(props(3600L),
                auth("alice", "p@ss", List.of("USER")));

        assertThrows(SwUnauthorizedException.class, () -> service.issueToken("alice", "wrong"));
    }

    @Test
    @DisplayName("issueToken rejects an unknown user")
    void issueTokenUnknownUser() {
        JwtTokenService service = new JwtTokenService(props(3600L),
                auth("alice", "p@ss", List.of("USER")));

        assertThrows(SwUnauthorizedException.class, () -> service.issueToken("bob", "p@ss"));
    }

    @Test
    @DisplayName("issueToken fails fast when the signing secret is not configured")
    void issueTokenMissingSecret() {
        JwtProperties properties = new JwtProperties("test-issuer", "test-audience", "   ", 3600L);
        JwtTokenService service = new JwtTokenService(properties,
                auth("alice", "p@ss", List.of("USER")));

        assertThrows(SwValidationException.class, () -> service.issueToken("alice", "p@ss"));
    }

    @Test
    @DisplayName("issueToken ignores users with blank credentials")
    void issueTokenIgnoresBlankUsers() {
        AuthProperties properties = new AuthProperties(List.of(
                new AuthProperties.DemoUser("", "", List.of("USER")),
                new AuthProperties.DemoUser("alice", "p@ss", List.of("USER"))
        ));
        JwtTokenService service = new JwtTokenService(props(3600L), properties);

        assertThrows(SwUnauthorizedException.class, () -> service.issueToken("", ""));
        assertNotNull(service.issueToken("alice", "p@ss").accessToken());
    }

    @Test
    @DisplayName("issueToken falls back to the default expiry when not configured")
    void issueTokenDefaultExpiry() {
        JwtTokenService service = new JwtTokenService(props(null),
                auth("alice", "p@ss", List.of("USER")));

        assertEquals(86400L, service.issueToken("alice", "p@ss").expiresInSeconds());
    }
}
