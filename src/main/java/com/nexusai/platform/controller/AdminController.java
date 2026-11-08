package com.nexusai.platform.controller;

import com.nexusai.platform.config.AuthProperties;
import com.nexusai.platform.config.JwtProperties;
import com.nexusai.platform.security.Roles;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminController {

    private final JwtProperties jwtProperties;
    private final AuthProperties authProperties;

    @PreAuthorize("hasRole('" + Roles.ADMIN + "')")
    @GetMapping(value = "/info", produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<AdminInfoResponse>> info() {
        int configuredUsers = authProperties == null || authProperties.users() == null
                ? 0
                : authProperties.users().size();
        AdminInfoResponse response = new AdminInfoResponse(
                jwtProperties.issuer(),
                jwtProperties.audience(),
                List.of(Roles.USER, Roles.ADMIN, Roles.AI_OPERATOR),
                configuredUsers
        );
        return Mono.just(ResponseEntity.ok(response));
    }

    public record AdminInfoResponse(
            String issuer,
            String audience,
            List<String> roles,
            int configuredUsers
    ) {
    }
}
