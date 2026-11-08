package com.nexusai.platform.controller;

import com.nexusai.platform.dto.AiSqlRequest;
import com.nexusai.platform.dto.AiSqlResponse;
import com.nexusai.platform.sql.AiSqlService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AiSqlController {

    private final AiSqlService aiSqlService;

    @PostMapping(value = "/ai/sql", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<AiSqlResponse>> process(@RequestBody @Valid AiSqlRequest request) {
        return aiSqlService.process(request).map(ResponseEntity::ok);
    }
}
