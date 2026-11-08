package com.nexusai.platform.observability;

public final class ObservationConstants {

    public static final String AI_CHAT_REQUESTS = "ai.chat.requests";
    public static final String AI_CHAT_LATENCY = "ai.chat.latency";
    public static final String AI_CHAT_STREAM_REQUESTS = "ai.chat.stream.requests";

    public static final String AI_RAG_REQUESTS = "ai.rag.requests";
    public static final String AI_RAG_RETRIEVAL_LATENCY = "ai.rag.retrieval.latency";
    public static final String AI_RAG_GENERATION_LATENCY = "ai.rag.generation.latency";
    public static final String AI_RAG_DOCUMENTS_INGESTED = "ai.rag.documents.ingested";
    public static final String AI_RAG_DOCUMENTS_DELETED = "ai.rag.documents.deleted";

    public static final String AI_EMBEDDING_LATENCY = "ai.embedding.latency";
    public static final String AI_EMBEDDING_REQUESTS = "ai.embedding.requests";
    public static final String AI_EMBEDDING_CACHE_HITS = "ai.embedding.cache.hits";

    public static final String AI_TOOL_CALLS = "ai.tool.calls";
    public static final String AI_TOOL_ERRORS = "ai.tool.errors";

    public static final String AI_MCP_CALLS = "ai.mcp.calls";
    public static final String AI_MCP_DISCOVERY = "ai.mcp.discovery";

    public static final String AI_MULTIMODAL_REQUESTS = "ai.multimodal.requests";
    public static final String AI_MULTIMODAL_LATENCY = "ai.multimodal.latency";

    public static final String AI_SQL_REQUESTS = "ai.sql.requests";
    public static final String AI_SQL_VALIDATION_FAILURES = "ai.sql.validation.failures";
    public static final String AI_SQL_EXEC_LATENCY = "ai.sql.exec.latency";

    public static final String RATE_LIMIT_TOTAL = "ai.ratelimit.total";
    public static final String RATE_LIMIT_EXCEEDED = "ai.ratelimit.exceeded";

    public static final String CORRELATION_ID_HEADER = "X-Correlation-Id";

    private ObservationConstants() {
    }
}
