package com.nexusai.platform.rag.advanced;

import com.nexusai.platform.dto.RagQueryRequest;
import com.nexusai.platform.dto.RagQueryResponse;
import reactor.core.publisher.Mono;

public interface AdvancedRagOrchestrator {

    Mono<RagQueryResponse> advancedQuery(RagQueryRequest request);
}
