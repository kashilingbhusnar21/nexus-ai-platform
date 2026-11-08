package com.nexusai.platform.controller;

import com.nexusai.platform.vectorstore.SemanticSearchService;
import com.nexusai.platform.vectorstore.VectorDocument;
import com.nexusai.platform.vectorstore.VectorSearchHit;
import com.nexusai.platform.vectorstore.VectorStoreDescriptor;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

/**
 * REST surface for the provider-neutral vector store. Works against {@link SemanticSearchService}
 * only, so the same API is served by the in-memory or Redis backend depending on configuration.
 */
@RestController
@RequestMapping("/api/v1/embeddings/vector-store")
@RequiredArgsConstructor
public class VectorStoreController {

    private final SemanticSearchService semanticSearchService;

    @PostMapping(value = "/documents", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<IndexResponse>> index(@RequestBody @Valid IndexRequest request) {
        List<VectorDocument> documents = request.documents().stream()
                .map(document -> new VectorDocument(document.id(), document.content(), document.metadata()))
                .toList();
        return semanticSearchService.index(documents)
                .map(indexed -> ResponseEntity.ok(new IndexResponse(indexed)));
    }

    @PostMapping(value = "/search", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<List<VectorSearchHit>>> search(@RequestBody @Valid SearchRequest request) {
        int topK = request.topK() != null ? request.topK() : 0;
        return semanticSearchService.search(request.query(), topK, request.tenantId())
                .map(ResponseEntity::ok);
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<VectorStoreDescriptor>> describe() {
        return semanticSearchService.describe().map(ResponseEntity::ok);
    }

    @DeleteMapping(value = "/documents")
    public Mono<ResponseEntity<Void>> delete(@RequestParam(value = "ids", required = false) List<String> ids) {
        return semanticSearchService.delete(ids).thenReturn(ResponseEntity.noContent().build());
    }

    public record DocumentInput(
            String id,
            @NotBlank(message = "content is required")
            @Size(max = 80_000, message = "content must not exceed 80,000 characters")
            String content,
            Map<String, Object> metadata
    ) {
    }

    public record IndexRequest(
            @NotEmpty(message = "documents must not be empty")
            @Valid
            List<DocumentInput> documents
    ) {
    }

    public record IndexResponse(int indexed) {
    }

    public record SearchRequest(
            @NotBlank(message = "query is required")
            @Size(max = 80_000, message = "query must not exceed 80,000 characters")
            String query,
            Integer topK,
            String tenantId
    ) {
    }
}
