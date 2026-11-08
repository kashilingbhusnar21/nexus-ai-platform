package com.nexusai.platform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * Configuration for the built-in demo credential store used to mint JWTs.
 *
 * <p>Credentials are supplied only through external configuration (environment variables or a
 * profile-specific YAML). The base configuration declares no users, so token issuance is disabled
 * until the operator provides real credentials.</p>
 */
@ConfigurationProperties(prefix = "auth")
public record AuthProperties(
        List<DemoUser> users
) {

    public record DemoUser(
            String username,
            String password,
            List<String> roles
    ) {
    }
}
