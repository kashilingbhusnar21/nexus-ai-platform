package com.nexusai.platform.vectorstore;

import java.util.Map;

/**
 * A document to be indexed in the vector store.
 *
 * @param id       caller supplied identifier; generated when absent
 * @param content  text that is embedded and stored
 * @param metadata optional metadata used for filtering (tenantId, category, source, ...)
 */
public record VectorDocument(
        String id,
        String content,
        Map<String, Object> metadata
) {
}
