package com.nexusai.platform.security;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.util.StringUtils;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebFluxSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final String jwtIssuerUri;
    private final ObjectProvider<ReactiveJwtDecoder> jwtDecoderProvider;
    private final ObjectProvider<ReactiveJwtAuthenticationConverter> jwtAuthenticationConverterProvider;

    public SecurityConfig(
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri:}") String jwtIssuerUri,
            ObjectProvider<ReactiveJwtDecoder> jwtDecoderProvider,
            ObjectProvider<ReactiveJwtAuthenticationConverter> jwtAuthenticationConverterProvider) {
        this.jwtIssuerUri = jwtIssuerUri;
        this.jwtDecoderProvider = jwtDecoderProvider;
        this.jwtAuthenticationConverterProvider = jwtAuthenticationConverterProvider;
    }

    @Bean
    public SecurityWebFilterChain springSecurityFilterChain(ServerHttpSecurity http) {
        http.csrf(csrf -> csrf.disable())
                .cors(cors -> cors.configurationSource(corsConfigurationSourcePermissive()))
                .authorizeExchange(exchanges -> exchanges
                        .pathMatchers(
                                "/actuator/health/**",
                                "/actuator/info",
                                "/swagger-ui.html",
                                "/v3/api-docs/**",
                                "/webjars/**",
                                "/api/v1/auth/token",
                                "/api/v1/chat/helloGemeni",
                                "/api/chat",
                                "/mcp",
                                "/mcp/**",
                                "/favicon.ico"
                        ).permitAll()
                        .pathMatchers("/api/v1/admin/**").hasRole(com.nexusai.platform.security.Roles.ADMIN)
                        .pathMatchers("/api/v1/**").authenticated()
                        .anyExchange().authenticated()
                )
                .formLogin(formLogin -> formLogin.disable())
                .httpBasic(httpBasic -> httpBasic.disable());

        configureJwtResourceServer(http);

        return http.build();
    }

    /**
     * Enables Bearer-token decoding when either an external issuer is configured (OAuth2 resource
     * server) or the platform can validate its own symmetric tokens ({@code jwt.secret}).
     */
    private void configureJwtResourceServer(ServerHttpSecurity http) {
        if (StringUtils.hasText(jwtIssuerUri)) {
            http.oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()));
            return;
        }
        ReactiveJwtDecoder jwtDecoder = jwtDecoderProvider.getIfAvailable();
        if (jwtDecoder == null) {
            return;
        }
        ReactiveJwtAuthenticationConverter converter = jwtAuthenticationConverterProvider.getIfAvailable();
        http.oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> {
            jwt.jwtDecoder(jwtDecoder);
            if (converter != null) {
                jwt.jwtAuthenticationConverter(converter);
            }
        }));
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSourcePermissive() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOriginPatterns(List.of("*"));
        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setAllowCredentials(true);
        configuration.setExposedHeaders(List.of("*"));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    public static class GrantedAuthorityDefaults {
        private final String rolePrefix;

        public GrantedAuthorityDefaults(String rolePrefix) {
            this.rolePrefix = rolePrefix;
        }

        public GrantedAuthority getAuthority(String role) {
            String roleName = role != null && role.startsWith("ROLE_")
                    ? role.substring(5)
                    : role;
            String authority = rolePrefix + (roleName == null ? "" : roleName);
            // SimpleGrantedAuthority rejects blank text, so fall back to a lightweight
            // authority for the null/blank-role edge case instead of throwing.
            return authority.isEmpty() ? () -> "" : new SimpleGrantedAuthority(authority);
        }

        public String getRolePrefix() {
            return rolePrefix;
        }
    }
}
