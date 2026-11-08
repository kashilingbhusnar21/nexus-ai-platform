package com.nexusai.platform.controller;

import com.nexusai.platform.dto.ClassifyRequest;
import com.nexusai.platform.dto.ClassifyResponse;
import com.nexusai.platform.dto.ExtractRequest;
import com.nexusai.platform.dto.ExtractResponse;
import com.nexusai.platform.dto.SummarizeRequest;
import com.nexusai.platform.dto.SummarizeResponse;
import com.nexusai.platform.structured.StructuredAiService;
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
@RequestMapping("/api/v1/ai")
@RequiredArgsConstructor
public class StructuredAiController {

    private final StructuredAiService structuredAiService;

    @PostMapping(value = "/extract", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<ExtractResponse>> extract(@RequestBody @Valid ExtractRequest req) {
        return structuredAiService.extract(req).map(ResponseEntity::ok);
    }

    @PostMapping(value = "/summarize", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<SummarizeResponse>> summarize(@RequestBody @Valid SummarizeRequest req) {
        return structuredAiService.summarize(req).map(ResponseEntity::ok);
    }

    @PostMapping(value = "/classify", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<ClassifyResponse>> classify(@RequestBody @Valid ClassifyRequest req) {
        return structuredAiService.classify(req).map(ResponseEntity::ok);
    }
}
