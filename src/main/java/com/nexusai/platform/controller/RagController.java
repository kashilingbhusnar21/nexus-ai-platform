package com.nexusai.platform.controller;

import com.nexusai.platform.dto.RagDocumentIngestRequest;
import com.nexusai.platform.dto.RagDocumentResponse;
import com.nexusai.platform.dto.RagQueryRequest;
import com.nexusai.platform.dto.RagQueryResponse;
import com.nexusai.platform.dto.RagUploadResponse;
import com.nexusai.platform.rag.RagService;
import com.nexusai.platform.rag.advanced.AdvancedRagOrchestrator;
import com.nexusai.platform.rag.advanced.AdvancedRagService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.multipart.FilePart;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/v1/rag")
@RequiredArgsConstructor
public class RagController {

    private final RagService ragService;
    private final AdvancedRagOrchestrator advancedRagOrchestrator;
    private final AdvancedRagService advancedRagService;

    @PostMapping(value = "/documents", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<RagDocumentResponse>> ingestDocument(@RequestBody @Valid RagDocumentIngestRequest request) {
        return ragService.ingestDocument(request).map(ResponseEntity::ok);
    }

    @PostMapping(value = "/documents/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<RagUploadResponse>> uploadDocument(
            @RequestPart("file") FilePart file,
            @RequestParam(value = "source", required = false) String source,
            @RequestParam(value = "category", required = false) String category,
            @RequestParam(value = "tenantId", required = false) String tenantId) {
        return ragService.ingestUploadedDocument(file, source, category, tenantId).map(ResponseEntity::ok);
    }

    @GetMapping(value = "/documents", produces = MediaType.APPLICATION_JSON_VALUE)
    public Flux<RagDocumentResponse> listDocuments() {
        return ragService.listDocuments();
    }

    @DeleteMapping(value = "/documents/{documentId}")
    public Mono<ResponseEntity<Void>> deleteDocument(@PathVariable String documentId) {
        return ragService.deleteDocument(documentId)
                .thenReturn(ResponseEntity.noContent().build());
    }

    @PostMapping(value = "/query", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<RagQueryResponse>> query(@RequestBody @Valid RagQueryRequest request) {
        return ragService.query(request).map(ResponseEntity::ok);
    }

    @PostMapping(value = "/query/advanced", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<RagQueryResponse>> advancedQuery(@RequestBody @Valid RagQueryRequest request) {
        return advancedRagOrchestrator.advancedQuery(request).map(ResponseEntity::ok);
    }

    @GetMapping(value = "/query/explain", produces = MediaType.APPLICATION_JSON_VALUE)
    public Flux<RagQueryResponse.Source> explainSources(@Valid RagQueryRequest request) {
        return advancedRagService.explainTopSources(request);
    }
}
