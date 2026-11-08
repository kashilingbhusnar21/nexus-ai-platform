package com.nexusai.platform.controller;

import com.nexusai.platform.embedding.EmbeddingService;
import com.nexusai.platform.exception.SwValidationException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/embeddings")
@RequiredArgsConstructor
public class EmbeddingController {

    private final EmbeddingService embeddingService;

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<EmbeddingResponse>> embed(@RequestBody @Valid EmbeddingRequest request) {
        return embeddingService.embed(request.text())
                .map(vector -> ResponseEntity.ok(new EmbeddingResponse(
                        "embedding",
                        truncateReturnVector(vector, request.includeFullVector()),
                        vector.length,
                        Boolean.TRUE.equals(request.includeFullVector()) ? vector.length : 0
                )));
    }

    @GetMapping(value = "/metadata", produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<EmbeddingService.EmbeddingMetadata>> metadata() {
        return embeddingService.metadata().map(ResponseEntity::ok);
    }

    public record EmbeddingRequest(
            @NotBlank(message = "text is required")
            @Size(max = 80_000, message = "text must not exceed 80,000 characters")
            String text,
            Boolean includeFullVector
    ) {
    }

    public record EmbeddingResponse(
            String object,
            Object data,
            Integer dimensions,
            Integer fullDimensions
    ) {
    }

    private static Object truncateReturnVector(float[] vector, Boolean includeFull) {
        if (vector == null) return new float[0];
        if (Boolean.TRUE.equals(includeFull)) {
            return vector;
        }
        int preview = Math.min(8, vector.length);
        float[] head = new float[preview];
        System.arraycopy(vector, 0, head, 0, preview);
        return Map.of(
                "previewFirst", preview,
                "values", head
        );
    }
}
