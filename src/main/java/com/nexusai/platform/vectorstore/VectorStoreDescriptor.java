package com.nexusai.platform.vectorstore;

/**
 * Describes the active vector store backend so clients and the UI can display which
 * implementation is in use without leaking provider-specific classes.
 */
public record VectorStoreDescriptor(
        String backend,
        String indexName,
        Integer dimensions,
        Long documentCount,
        boolean schemaInitialized
) {
}
