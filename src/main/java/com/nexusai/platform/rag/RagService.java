package com.nexusai.platform.rag;

import com.nexusai.platform.dto.RagDocumentIngestRequest;
import com.nexusai.platform.dto.RagDocumentResponse;
import com.nexusai.platform.dto.RagQueryRequest;
import com.nexusai.platform.dto.RagQueryResponse;
import com.nexusai.platform.dto.RagUploadResponse;
import org.springframework.http.codec.multipart.FilePart;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface RagService {

    Mono<RagDocumentResponse> ingestDocument(RagDocumentIngestRequest request);

    Mono<RagUploadResponse> ingestUploadedDocument(FilePart filePart,
                                                   String source,
                                                   String category,
                                                   String tenantId);

    Flux<RagDocumentResponse> listDocuments();

    Mono<Void> deleteDocument(String documentId);

    Mono<RagQueryResponse> query(RagQueryRequest request);
}
