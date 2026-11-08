package com.nexusai.platform.vectorstore;

import java.util.Map;

/**
 * A single similarity-search result. Deliberately provider agnostic: no Redis or Spring AI
 * types are exposed outside the {@link SemanticSearchService} boundary.
 */
public record VectorSearchHit(
        String id,
        String content,
        Double score,
        Map<String, Object> metadata
) {
}
