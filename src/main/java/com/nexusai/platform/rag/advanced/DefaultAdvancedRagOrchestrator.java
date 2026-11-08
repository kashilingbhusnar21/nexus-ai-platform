package com.nexusai.platform.rag.advanced;

import com.nexusai.platform.dto.RagQueryRequest;
import com.nexusai.platform.dto.RagQueryResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

@Component
@RequiredArgsConstructor
public class DefaultAdvancedRagOrchestrator implements AdvancedRagOrchestrator {

    private final AdvancedRagService advancedRagService;

    @Override
    public Mono<RagQueryResponse> advancedQuery(RagQueryRequest request) {
        return advancedRagService.advancedQuery(request);
    }
}
