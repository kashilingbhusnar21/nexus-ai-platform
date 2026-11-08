package com.nexusai.platform.security;

import com.nexusai.platform.config.JwtProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverter;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Configures symmetric (HS256) Bearer-token validation so the platform can issue and verify its own
 * JWTs without an external identity provider.
 *
 * <p>The {@link ReactiveJwtDecoder} is created only when {@code jwt.secret} is configured, keeping
 * the default profile free of any signing material.</p>
 */
@Configuration
public class JwtConfig {

    private static final String ROLES_CLAIM = "roles";
    private static final String ROLE_PREFIX = "ROLE_";
    private static final String HMAC_ALGORITHM = "HmacSHA256";

    @Bean
    @ConditionalOnExpression("'${jwt.secret:}' != ''")
    public ReactiveJwtDecoder reactiveJwtDecoder(JwtProperties jwtProperties) {
        SecretKey key = new SecretKeySpec(jwtProperties.secret().getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM);
        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder.withSecretKey(key)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        decoder.setJwtValidator(tokenValidator(jwtProperties));
        return decoder;
    }

    @Bean
    public ReactiveJwtAuthenticationConverter jwtAuthenticationConverter() {
        ReactiveJwtAuthenticationConverter converter = new ReactiveJwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            List<String> roles = jwt.getClaimAsStringList(ROLES_CLAIM);
            if (roles == null || roles.isEmpty()) {
                return Flux.empty();
            }
            return Flux.fromIterable(roles)
                    .filter(StringUtils::hasText)
                    .map(role -> (GrantedAuthority) new SimpleGrantedAuthority(ROLE_PREFIX + role));
        });
        return converter;
    }

    private OAuth2TokenValidator<Jwt> tokenValidator(JwtProperties jwtProperties) {
        List<OAuth2TokenValidator<Jwt>> validators = new ArrayList<>();
        if (StringUtils.hasText(jwtProperties.issuer())) {
            validators.add(new JwtIssuerValidator(jwtProperties.issuer()));
        }
        if (StringUtils.hasText(jwtProperties.audience())) {
            validators.add(new JwtAudienceValidator(jwtProperties.audience()));
        }
        return validators.isEmpty()
                ? JwtValidators.createDefault()
                : JwtValidators.createDefaultWithValidators(validators);
    }
}
