package com.nexusai.platform.controller;

import com.nexusai.platform.dto.ImageAnalyzeRequest;
import com.nexusai.platform.dto.ImageAnalyzeResponse;
import com.nexusai.platform.multimodal.MultimodalAiService;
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
public class MultimodalController {

    private final MultimodalAiService multimodalAiService;

    @PostMapping(value = "/ai/image-analyze", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<ImageAnalyzeResponse>> analyzeImage(@RequestBody @Valid ImageAnalyzeRequest request) {
        return multimodalAiService.analyzeImage(request).map(ResponseEntity::ok);
    }
}
