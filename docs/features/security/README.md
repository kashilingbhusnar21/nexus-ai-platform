# Security — Feature Documentation

## Overview & Requirements

The security feature secures the platform with **Spring Security for WebFlux**: JWT-based authentication
via the OAuth2 Resource Server, a built-in token endpoint that mints symmetric (HS256) JWTs for a
configured demo credential store, role-based authorization at the exchange and method level, permissive
CORS for the Swagger UI/demo frontends, and a small role vocabulary.

PROJECT_SPEC §31 ("Security") requires Spring Security with JWT authentication and the roles `USER`,
`ADMIN`, `AI_OPERATOR`, with `/api/v1/admin/**` restricted to `ADMIN` and secrets never hardcoded or
logged.

## Implementation Details

| Class | Responsibility |
|-------|----------------|
| `security/SecurityConfig` | `@EnableWebFluxSecurity` + `@EnableMethodSecurity`. Builds the `SecurityWebFilterChain`, CORS source, and JWT resource-server wiring. |
| `security/Roles` | Constants `USER`, `ADMIN`, `AI_OPERATOR`. |
| `security/JwtConfig` | Creates the `ReactiveJwtDecoder` (HS256, gated on `jwt.secret`) and the `ReactiveJwtAuthenticationConverter` that maps the `roles` claim to `ROLE_*` authorities. |
| `security/JwtTokenService` | Mints signed HS256 JWTs for the configured demo users (`auth.users`); rejects invalid credentials with `SwUnauthorizedException` and fails fast when no signing secret is configured. |
| `security/SecurityConfig.GrantedAuthorityDefaults` | Helper to build `GrantedAuthority` values, stripping a `ROLE_` prefix and (optionally) prepending a custom prefix. |
| `controller/AuthController` | `POST /api/v1/auth/token` — exchanges credentials for a Bearer token. |
| `controller/AdminController` | `GET /api/v1/admin/info` — admin-only, guarded by both the path rule and `@PreAuthorize("hasRole('ADMIN')")`. |
| `config/JwtProperties` | Typed binding for `jwt.issuer`, `jwt.audience`, `jwt.secret`, `jwt.expire-seconds`. |
| `config/AuthProperties` | Typed binding for the demo credential store `auth.users` (username/password/roles). |

Chain configuration (`src/main/java/com/nexusai/platform/security/SecurityConfig.java`):

- CSRF disabled, CORS uses `corsConfigurationSourcePermissive()`, form login and HTTP basic disabled.
- Authorization rules (in order):
  1. `permitAll` for `/actuator/health/**`, `/actuator/info`, `/swagger-ui.html`, `/v3/api-docs/**`,
     `/webjars/**`, `/api/v1/auth/token`, `/api/v1/chat/helloGemeni`, `/api/chat`, `/mcp`, `/mcp/**`,
     `/favicon.ico`.
  2. `/api/v1/admin/**` → `hasRole(Roles.ADMIN)`.
  3. `/api/v1/**` → `authenticated()`.
  4. any other exchange → `authenticated()`.
- The JWT resource server is enabled when **either** `spring.security.oauth2.resourceserver.jwt.issuer-uri`
  is non-blank (external issuer) **or** a `ReactiveJwtDecoder` bean exists (i.e. `jwt.secret` is set, so
  the platform validates its own tokens). When neither is configured, the chain runs without Bearer-token
  decoding.

```mermaid
flowchart LR
    R[Request] --> M{Path?}
    M -->|actuator health/info, swagger, /mcp, /api/chat, /api/v1/auth/token| P[permitAll]
    M -->|/api/v1/admin/**: hasRole ADMIN| A[ADMIN only]
    M -->|/api/v1/** or other| AU[authenticated]
    AU -. issuer-uri or jwt.secret configured .-> JWT[OAuth2 JWT resource server]
```

### Token issuance and validation

`JwtTokenService.issueToken(username, password)` looks the caller up in `auth.users` (constant-time
comparison via `MessageDigest.isEqual`), then signs a JWT with `NimbusJwtEncoder.withSecretKey(...)`
using HS256. Claims: `iss`, `sub`, `aud`, `iat`, `exp`, and a `roles` array. Users with a blank
username or password are ignored, so profile placeholders (`${DEMO_USER_USERNAME:}`) stay disabled
until real values are provided.

`JwtConfig.reactiveJwtDecoder(...)` builds a `NimbusReactiveJwtDecoder` with `MacAlgorithm.HS256` and a
validator chain of `JwtValidators.createDefaultWithValidators(...)` (timestamp validation plus
`JwtIssuerValidator`/`JwtAudienceValidator` when `jwt.issuer`/`jwt.audience` are set). The
`ReactiveJwtAuthenticationConverter` maps the `roles` claim to `ROLE_<role>` authorities so
`hasRole(...)` matches.

CORS: `allowedOriginPatterns("*")`, methods
`GET, POST, PUT, DELETE, PATCH, OPTIONS`, all headers allowed, credentials allowed, all response headers
exposed (`SecurityConfig.java`).

Roles: `USER` for standard AI operations, `ADMIN` for `/api/v1/admin/**` and the `@PreAuthorize` method
guard, `AI_OPERATOR` for AI operations.

## API Specification

| Method | Path | Auth | Description |
|--------|------|------|-------------|
| `POST` | `/api/v1/auth/token` | permitAll | Exchange `username`/`password` for a Bearer JWT. |
| `GET` | `/api/v1/admin/info` | `hasRole(ADMIN)` + `@PreAuthorize` | Admin summary: issuer, audience, role vocabulary, configured-user count (no secrets). |

`POST /api/v1/auth/token` request/response:

```json
// request
{ "username": "alice", "password": "s3cret" }

// 200 response
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
  "tokenType": "Bearer",
  "expiresInSeconds": 3600,
  "subject": "alice",
  "roles": ["USER", "AI_OPERATOR"]
}
```

Failures are surfaced through the shared error model
(`src/main/java/com/nexusai/platform/exception/ErrorCode.java`): invalid credentials → `AUTHENTICATION_FAILURE`
(401), missing signing secret → `VALIDATION_ERROR` (400), forbidden → `AUTHORIZATION_FAILURE` (403).

Authorization matrix applied to the application:

| Path pattern | Rule | Notes |
|--------------|------|-------|
| `/actuator/health/**`, `/actuator/info` | permitAll | Unauthenticated health/info probes. |
| `/swagger-ui.html`, `/v3/api-docs/**`, `/webjars/**`, `/favicon.ico` | permitAll | API docs / static assets. |
| `/api/v1/auth/token` | permitAll | Token issuance. |
| `/api/v1/chat/helloGemeni`, `/api/chat` | permitAll | Legacy demo chat endpoints. |
| `/mcp`, `/mcp/**` | permitAll | MCP server transport surface. |
| `/api/v1/admin/**` | `hasRole(ADMIN)` | Admin operations (also `@PreAuthorize`). |
| `/api/v1/**` | authenticated | All other versioned APIs. |
| any other exchange | authenticated | Default deny. |

## Configuration

`jwt.*` (`JwtProperties`, prefix `jwt`) is bound from `src/main/resources/application.yml`:

| Property | Env var | Default | Description |
|----------|---------|---------|-------------|
| `jwt.issuer` | `JWT_ISSUER` | `nexus-ai-platform` | Token issuer; validated on decode. |
| `jwt.audience` | `JWT_AUDIENCE` | `nexus-ai-platform` | Token audience; validated on decode. |
| `jwt.secret` | `JWT_SECRET` | (empty) | HS256 signing secret; when blank, token issuance and symmetric decoding are disabled. Use at least 32 bytes. |
| `jwt.expire-seconds` | `JWT_EXPIRE_SECONDS` | `86400` | Token lifetime. |

`auth.*` (`AuthProperties`, prefix `auth`) — the demo credential store:

| Property | Default | Description |
|----------|---------|-------------|
| `auth.users[].username` | (none) | Login name. |
| `auth.users[].password` | (none) | Password. |
| `auth.users[].roles[]` | (none) | One or more of `USER`, `ADMIN`, `AI_OPERATOR`. |

The base profile declares `auth.users: []`. The `local`/`docker` profiles provide placeholder entries
driven by `DEMO_USER_USERNAME`/`DEMO_USER_PASSWORD` and `DEMO_ADMIN_USERNAME`/`DEMO_ADMIN_PASSWORD`
(blank by default, ignored by `JwtTokenService`). The `test` profile ships clearly-marked test-only
credentials so token wiring can be exercised in CI.

Spring Security resource server (application.yml):

| Property | Env var | Default | Description |
|----------|---------|---------|-------------|
| `spring.security.oauth2.resourceserver.jwt.issuer-uri` | `JWT_ISSUER_URI` | (empty) | When set, Bearer JWTs are validated against this issuer (external IdP); takes precedence over the symmetric decoder. |

## Dependencies

From `build.gradle`:

- `org.springframework.boot:spring-boot-starter-security` — Spring Security core, WebFlux security,
  CORS support, method security.
- `org.springframework.boot:spring-boot-starter-oauth2-resource-server` — OAuth2 resource server with
  JWT decoder/validation (brings `spring-security-oauth2-jose`, i.e. Nimbus encoder/decoder).
- `org.springframework.security:spring-security-test` (test scope) — test support for security.

## Usage

```bash
# 1. Mint a token (requires JWT_SECRET + a configured auth user)
curl -s -X POST http://localhost:8080/api/v1/auth/token \
  -H "Content-Type: application/json" \
  -d '{"username":"alice","password":"s3cret"}'

# 2. Call a protected API with the returned token
curl -s -H "Authorization: Bearer <jwt>" \
  -X POST http://localhost:8080/api/v1/embeddings/vector-store/search \
  -H "Content-Type: application/json" -d '{"query":"Java","topK":5}'

# 3. Admin API requires the ADMIN role
curl -s -H "Authorization: Bearer <admin-jwt>" http://localhost:8080/api/v1/admin/info
```

Never place secrets in code or logs; provide `JWT_SECRET`, `JWT_ISSUER_URI`, and `DEMO_*` credentials via
environment variables.

## Testing

| Test class | Coverage |
|------------|----------|
| `src/test/java/com/nexusai/platform/security/RolesTest.java` | Role constants and `GrantedAuthorityDefaults` prefix handling. |
| `src/test/java/com/nexusai/platform/security/JwtTokenServiceTest.java` | Token issuance for valid credentials; rejection of wrong password/unknown user; fail-fast on missing secret; blank-credential users ignored; default expiry. |
| `src/test/java/com/nexusai/platform/security/JwtConfigTest.java` | Round-trip: a token minted by `JwtTokenService` is validated by the decoder and the converter maps `roles` to `ROLE_*`; a wrong-issuer token is rejected. |
| `src/test/java/com/nexusai/platform/controller/*Test.java` | Controller tests disable OAuth2 auto-configuration and register a permissive `SecurityWebFilterChain` (`@TestConfiguration`) so business behavior can be exercised without a token. |
| `src/test/java/com/nexusai/platform/config/ConfigurationPropertiesBindingTest.java` | Verifies `JwtProperties` binds under the `test` profile. |

## Known gaps (source-verified)

- Token issuance uses a **configuration-based demo credential store**, not a real identity provider.
  Production deployments should point `spring.security.oauth2.resourceserver.jwt.issuer-uri` at an
  external IdP (OAuth2 resource server) instead of the built-in symmetric issuer.
- Only **symmetric HS256** is supported for built-in tokens; asymmetric key pairs / JWKS rotation are out
  of scope.
- `AdminController` exposes a single read-only summary endpoint; a broader admin surface is not yet
  implemented.

## Related

- Learning doc: [`docs/learning/13-security.md`](../../learning/13-security.md)
- Observability feature: [`docs/features/observability/README.md`](../observability/README.md)
- ADR: [`docs/adr/ADR-008-AI-security-strategy.md`](../../adr/ADR-008-AI-security-strategy.md)
