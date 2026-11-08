package com.nexusai.platform.security;

import com.nexusai.platform.config.AuthProperties;
import com.nexusai.platform.config.JwtProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverter;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtConfigTest {

    private static final String SECRET = "test-secret-change-me-in-prod-0123456789ABCDEF";

    private static AuthProperties auth(String username, String password, List<String> roles) {
        return new AuthProperties(List.of(new AuthProperties.DemoUser(username, password, roles)));
    }

    @Test
    @DisplayName("decoder validates a token minted by JwtTokenService and the converter maps roles")
    void decoderValidatesIssuedTokenAndConverterMapsRoles() {
        JwtProperties properties = new JwtProperties("test-issuer", "test-audience", SECRET, 3600L);
        JwtConfig config = new JwtConfig();

        ReactiveJwtDecoder decoder = config.reactiveJwtDecoder(properties);
        ReactiveJwtAuthenticationConverter converter = config.jwtAuthenticationConverter();
        JwtTokenService tokenService = new JwtTokenService(properties,
                auth("alice", "p@ss", List.of("USER", "AI_OPERATOR")));

        String token = tokenService.issueToken("alice", "p@ss").accessToken();

        Jwt jwt = decoder.decode(token).block();
        assertNotNull(jwt);
        assertEquals("alice", jwt.getSubject());
        assertEquals("test-issuer", jwt.getClaimAsString("iss"));
        assertEquals(List.of("USER", "AI_OPERATOR"), jwt.getClaimAsStringList("roles"));

        List<String> authorities = converter.convert(jwt).block().getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toList());
        assertTrue(authorities.contains("ROLE_USER"), "Expected ROLE_USER in " + authorities);
        assertTrue(authorities.contains("ROLE_AI_OPERATOR"), "Expected ROLE_AI_OPERATOR in " + authorities);
    }

    @Test
    @DisplayName("decoder rejects a token signed with a different issuer")
    void decoderRejectsWrongIssuer() {
        JwtConfig config = new JwtConfig();

        JwtProperties minting = new JwtProperties("other-issuer", "test-audience", SECRET, 3600L);
        JwtTokenService tokenService = new JwtTokenService(minting,
                auth("alice", "p@ss", List.of("USER")));
        String token = tokenService.issueToken("alice", "p@ss").accessToken();

        JwtProperties validating = new JwtProperties("expected-issuer", "test-audience", SECRET, 3600L);
        ReactiveJwtDecoder decoder = config.reactiveJwtDecoder(validating);

        assertThrows(RuntimeException.class, () -> decoder.decode(token).block());
    }
}
