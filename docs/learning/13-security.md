# Security

**Security** here has two layers: conventional web security (authentication, authorization, CORS) and
AI-specific concerns (safe tools, read-only SQL, tenant isolation). This guide focuses on the Spring
Security foundation the platform uses and how it is configured.

> Feature reference: [`docs/features/security/README.md`](../features/security/README.md)

## Concepts

- **Authentication** — proving *who* the caller is. Here: a JWT validated by the OAuth2 Resource Server.
- **Authorization** — deciding *what* the caller may do. Here: exchange-level path rules plus roles.
- **Role** — a coarse authority such as `ADMIN`; Spring's `hasRole("ADMIN")` expects a `ROLE_ADMIN`
  authority (the `ROLE_` prefix is implicit).
- **CORS** — cross-origin rules that let a browser front-end call the API.
- **Resource server** — the Spring Security component that validates inbound Bearer JWTs.

## How it works in this codebase

`security/SecurityConfig` is a `@Configuration` with `@EnableWebFluxSecurity` and
`@EnableMethodSecurity`, and it exposes the `SecurityWebFilterChain`:

```java
http.csrf(csrf -> csrf.disable())
    .cors(cors -> cors.configurationSource(corsConfigurationSourcePermissive()))
    .authorizeExchange(exchanges -> exchanges
        .pathMatchers(/* health, swagger, /api/chat, /mcp, /api/v1/auth/token ... */).permitAll()
        .pathMatchers("/api/v1/admin/**").hasRole(Roles.ADMIN)
        .pathMatchers("/api/v1/**").authenticated()
        .anyExchange().authenticated())
    .formLogin(f -> f.disable())
    .httpBasic(h -> h.disable());

// External IdP takes precedence; otherwise the platform validates its own HS256 tokens
// (the ReactiveJwtDecoder bean exists only when jwt.secret is configured).
if (StringUtils.hasText(jwtIssuerUri)) {
    http.oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()));
} else if (reactiveJwtDecoder != null) {
    http.oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt
        .jwtDecoder(reactiveJwtDecoder)
        .jwtAuthenticationConverter(jwtAuthenticationConverter)));
}
```

Roles are constants in `security/Roles`: `USER`, `ADMIN`, `AI_OPERATOR`. The
`SecurityConfig.GrantedAuthorityDefaults` helper can strip a `ROLE_` prefix and apply a custom prefix
when building `GrantedAuthority` values.

The platform can mint its own tokens: `POST /api/v1/auth/token` calls `security/JwtTokenService`, which
validates the caller against `auth.users`, signs an HS256 JWT (`iss`, `sub`, `aud`, `iat`, `exp`, `roles`)
with `NimbusJwtEncoder.withSecretKey(...)`. On the way in, `security/JwtConfig` builds a
`NimbusReactiveJwtDecoder` (HS256 + issuer/audience/timestamp validators) and a
`ReactiveJwtAuthenticationConverter` that maps the `roles` claim to `ROLE_<role>` authorities.

Authorization matrix:

| Path pattern | Rule |
|--------------|------|
| `/actuator/health/**`, `/actuator/info`, `/swagger-ui.html`, `/v3/api-docs/**`, `/webjars/**`, `/favicon.ico` | permitAll |
| `/api/v1/auth/token` | permitAll |
| `/api/v1/chat/helloGemeni`, `/api/chat` | permitAll |
| `/mcp`, `/mcp/**` | permitAll |
| `/api/v1/admin/**` | `hasRole(ADMIN)` + `@PreAuthorize` |
| `/api/v1/**` | authenticated |
| everything else | authenticated |

`config/JwtProperties` binds `jwt.issuer`, `jwt.audience`, `jwt.secret`, `jwt.expire-seconds`;
`config/AuthProperties` binds the demo credential store `auth.users`. The resource server is activated
when either `spring.security.oauth2.resourceserver.jwt.issuer-uri` is set (external IdP) or
`jwt.secret` is set (self-issued HS256 tokens).

```mermaid
flowchart LR
    R[Request] --> M{Path matcher}
    M -->|public paths, /api/v1/auth/token| OK[permitAll]
    M -->|/api/v1/admin/**| ADM[hasRole ADMIN]
    M -->|/api/v1/**| AUTH[authenticated]
    AUTH --> JWT[OAuth2 JWT resource server]
    JWT -->|valid Bearer| OK2[controller]
```

## Example

```bash
# Public health check
curl -s http://localhost:8080/actuator/health

# Mint a token (requires JWT_SECRET and a configured auth.users entry)
curl -s -X POST http://localhost:8080/api/v1/auth/token \
  -H "Content-Type: application/json" -d '{"username":"alice","password":"s3cret"}'

# Protected API requires the Bearer token
curl -s -H "Authorization: Bearer $TOKEN" \
  -X POST http://localhost:8080/api/v1/embeddings/vector-store/search \
  -H "Content-Type: application/json" -d '{"query":"Java","topK":5}'

# Admin API requires the ADMIN role
curl -s -H "Authorization: Bearer $ADMIN_TOKEN" http://localhost:8080/api/v1/admin/info
```

Configure the security stack with environment variables:

```bash
export JWT_SECRET=at-least-32-bytes-long-change-me
export JWT_ISSUER_URI=https://issuer.example.com   # optional: delegate to an external IdP
java -jar app.jar
```

## Common pitfalls

- **Roles vs. authorities**: `hasRole("ADMIN")` checks for the `ROLE_ADMIN` authority; a token whose
  `roles` claim you map to bare `ADMIN` will not match unless the prefix is handled (the platform's
  converter adds `ROLE_`).
- **JWT decoding is gated**: with neither `issuer-uri` nor `jwt.secret` set, the resource server is not
  configured, so every `/api/v1/**` call fails authorization even with a token.
- **Permissive CORS**: `allowedOriginPatterns("*")` is convenient for demos but must be narrowed for
  production.
- **Demo credential store**: `auth.users` is a configuration-based store for local/demo use; production
  should delegate to an external IdP via `issuer-uri`.
- **Never log secrets**: the failed-login path deliberately omits the attempted username/password.

## Related

- Feature documentation: [`docs/features/security/README.md`](../features/security/README.md)
- Observability learning: [`docs/learning/12-observability.md`](12-observability.md)
- ADR: [`docs/adr/ADR-008-AI-security-strategy.md`](../adr/ADR-008-AI-security-strategy.md)
