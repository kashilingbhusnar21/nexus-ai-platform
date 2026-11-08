package com.nexusai.platform.rag;

import com.nexusai.platform.config.AiProperties;
import com.nexusai.platform.config.RagProperties;
import com.nexusai.platform.dto.RagDocumentIngestRequest;
import com.nexusai.platform.dto.RagDocumentResponse;
import com.nexusai.platform.dto.RagQueryRequest;
import com.nexusai.platform.dto.RagQueryResponse;
import com.nexusai.platform.dto.RagUploadResponse;
import com.nexusai.platform.exception.ErrorCode;
import com.nexusai.platform.exception.SwBpmJsonApiException;
import com.nexusai.platform.exception.SwResourceNotFoundException;
import com.nexusai.platform.exception.SwValidationException;
import com.nexusai.platform.prompt.PromptResourceService;
import com.nexusai.platform.resilience.AiResilienceService;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.codec.multipart.FilePart;
import org.springframework.stereotype.Service;
import org.springframework.util.StopWatch;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class InMemoryRagService implements RagService {

    private static final String NO_DATA_PHRASE = "Sufficient information was not found in the retrieved documents.";
    private static final String STATUS_INGESTED = "INGESTED";
    private static final long DEFAULT_MAX_FILE_SIZE_BYTES = 10L * 1024L * 1024L;

    private final ChatClient.Builder chatClientBuilder;
    private final PromptResourceService prompts;
    private final RagProperties ragProperties;
    private final AiProperties aiProperties;
    private final AiResilienceService resilience;

    private final Map<String, StoredDocument> documents = new ConcurrentHashMap<>();
    private final AtomicLong documentSequence = new AtomicLong();

    public InMemoryRagService(ChatClient.Builder chatClientBuilder,
                              PromptResourceService prompts,
                              RagProperties ragProperties,
                              AiProperties aiProperties,
                              AiResilienceService resilience) {
        this.chatClientBuilder = chatClientBuilder;
        this.prompts = prompts;
        this.ragProperties = ragProperties;
        this.aiProperties = aiProperties;
        this.resilience = resilience;
    }

    @Override
    public Mono<RagDocumentResponse> ingestDocument(RagDocumentIngestRequest request) {
        return Mono.fromCallable(() -> {
            validateContentType(request.contentType());
            String documentId = UUID.randomUUID().toString();
            Instant now = Instant.now();
            byte[] contentBytes = request.content().getBytes(StandardCharsets.UTF_8);
            List<StoredChunk> chunks = splitIntoChunks(documentId, request.content());
            StoredDocument document = new StoredDocument(
                    documentId,
                    request.fileName().trim(),
                    request.contentType().trim(),
                    normalizeBlank(request.source()),
                    normalizeBlank(request.category()),
                    normalizeBlank(request.tenantId()),
                    request.content(),
                    chunks,
                    (long) contentBytes.length,
                    derivePageCount(request.contentType(), request.content()),
                    sha256Hex(contentBytes),
                    STATUS_INGESTED,
                    now,
                    documentSequence.incrementAndGet()
            );
            documents.put(documentId, document);
            return toResponse(document);
        }).subscribeOn(Schedulers.boundedElastic());
    }

    @Override
    public Mono<RagUploadResponse> ingestUploadedDocument(FilePart filePart,
                                                          String source,
                                                          String category,
                                                          String tenantId) {
        long maxBytes = maxFileSizeBytes();
        String fileName = filePart.filename();
        String contentType = filePart.headers().getContentType() != null
                ? filePart.headers().getContentType().toString()
                : guessContentTypeFromName(fileName);

        return Mono.<String>fromCallable(() -> validateUploadBasics(fileName, contentType, maxBytes))
                .flatMap(validCt -> aggregateContent(filePart.content(), maxBytes))
                .subscribeOn(Schedulers.boundedElastic())
                .flatMap(bytes -> Mono.fromCallable(() -> {
                    String content = decodeTextContent(contentType, bytes);
                    String documentId = UUID.randomUUID().toString();
                    Instant now = Instant.now();
                    List<StoredChunk> chunks = splitIntoChunks(documentId, content);
                    StoredDocument document = new StoredDocument(
                            documentId,
                            fileName != null ? fileName : "upload.bin",
                            contentType,
                            normalizeBlank(source),
                            normalizeBlank(category),
                            normalizeBlank(tenantId),
                            content,
                            chunks,
                            (long) bytes.length,
                            derivePageCount(contentType, content),
                            sha256Hex(bytes),
                            STATUS_INGESTED,
                            now,
                            documentSequence.incrementAndGet()
                    );
                    documents.put(documentId, document);
                    return new RagUploadResponse(
                            documentId,
                            document.fileName(),
                            document.contentType(),
                            document.sizeBytes(),
                            document.chunks().size(),
                            document.status(),
                            "Document ingested successfully",
                            document.createdAt()
                    );
                }).subscribeOn(Schedulers.boundedElastic()))
                .onErrorMap(e -> !(e instanceof SwBpmJsonApiException),
                        e -> new SwBpmJsonApiException(ErrorCode.LLM_FAILURE, "Document upload ingestion failed: " + e.getMessage(), e) {
                        });
    }

    @Override
    public Flux<RagDocumentResponse> listDocuments() {
        Comparator<StoredDocument> newestFirst = Comparator
                .comparing(StoredDocument::createdAt)
                .thenComparingLong(StoredDocument::sequence)
                .reversed();
        return Flux.defer(() -> Flux.fromStream(documents.values().stream()
                .sorted(newestFirst)
                .map(this::toResponse)));
    }

    @Override
    public Mono<Void> deleteDocument(String documentId) {
        return Mono.fromRunnable(() -> {
            if (!StringUtils.hasText(documentId)) {
                throw new SwValidationException("documentId is required");
            }
            StoredDocument removed = documents.remove(documentId);
            if (removed == null) {
                throw new SwResourceNotFoundException("Document not found: " + documentId);
            }
        }).subscribeOn(Schedulers.boundedElastic()).then();
    }

    @Override
    public Mono<RagQueryResponse> query(RagQueryRequest request) {
        return resilience.wrapLlmCall("rag.query", () -> Mono.fromCallable(() -> {
            StopWatch retrievalWatch = new StopWatch();
            retrievalWatch.start();

            int topK = request.topK() != null
                    ? request.topK()
                    : (ragProperties.topKDefault() != null ? ragProperties.topKDefault() : 5);

            List<ScoredChunk> candidateChunks = documents.values().stream()
                    .filter(doc -> filterByTenant(doc, request.tenantId()))
                    .filter(doc -> filterByCategory(doc, request.category()))
                    .flatMap(doc -> doc.chunks().stream().map(chunk -> scoreChunk(doc, chunk, request.question())))
                    .toList();

            List<ScoredChunk> scoredChunks = candidateChunks.stream()
                    .filter(scored -> scored.score() > 0.0d)
                    .sorted(Comparator.comparing(ScoredChunk::score).reversed())
                    .limit(topK)
                    .toList();

            retrievalWatch.stop();

            if (scoredChunks.isEmpty()) {
                return new RagQueryResponse(
                        NO_DATA_PHRASE,
                        List.of(),
                        retrievalWatch.getTotalTimeMillis(),
                        0L,
                        new RagQueryResponse.Metadata(candidateChunks.size(), topK, null, null, null)
                );
            }

            String context = buildContext(scoredChunks);

            StopWatch generationWatch = new StopWatch();
            generationWatch.start();
            String answer = generateAnswer(context, request.question());
            generationWatch.stop();

            List<RagQueryResponse.Source> sources = scoredChunks.stream()
                    .map(scored -> buildSource(scored))
                    .toList();

            return new RagQueryResponse(
                    answer,
                    sources,
                    retrievalWatch.getTotalTimeMillis(),
                    generationWatch.getTotalTimeMillis(),
                    new RagQueryResponse.Metadata(candidateChunks.size(), topK, null, null, null)
            );
        }).subscribeOn(Schedulers.boundedElastic()), aiTimeoutMs())
                .onErrorMap(e -> !(e instanceof SwBpmJsonApiException),
                        e -> new SwBpmJsonApiException(ErrorCode.LLM_FAILURE, "RAG query failed: " + e.getMessage(), e) {
                        });
    }

    private long aiTimeoutMs() {
        if (aiProperties == null || aiProperties.chat() == null || aiProperties.chat().timeoutMs() == null) {
            return 0L;
        }
        long timeout = aiProperties.chat().timeoutMs();
        return timeout > 0 ? timeout : 0L;
    }

    private String generateAnswer(String context, String question) {
        String systemPrompt = prompts.resolve(PromptResourceService.RAG_SYSTEM, Map.of(
                "context", context,
                "question", question,
                "noDataPhrase", NO_DATA_PHRASE
        ));
        return chatClientBuilder.build()
                .prompt()
                .system(systemPrompt)
                .user(question)
                .call()
                .content();
    }

    private RagDocumentResponse toResponse(StoredDocument document) {
        return new RagDocumentResponse(
                document.documentId(),
                document.fileName(),
                document.contentType(),
                document.source(),
                document.category(),
                document.tenantId(),
                document.chunks().size(),
                document.sizeBytes(),
                document.pageCount(),
                document.checksum(),
                document.status(),
                document.createdAt()
        );
    }

    private RagQueryResponse.Source buildSource(ScoredChunk scored) {
        StoredDocument doc = scored.document();
        StoredChunk chunk = scored.chunk();
        String snippet = chunk.content().length() > 240
                ? chunk.content().substring(0, 240) + "..."
                : chunk.content();
        Integer page = derivePageForChunk(doc, chunk);
        String sourceUri = StringUtils.hasText(doc.source()) ? doc.source() : null;
        return new RagQueryResponse.Source(
                doc.documentId(),
                doc.fileName(),
                page,
                chunk.chunkId(),
                scored.score(),
                snippet,
                sourceUri,
                doc.category(),
                doc.tenantId(),
                doc.contentType()
        );
    }

    private String validateUploadBasics(String fileName, String contentType, long maxBytes) {
        if (!StringUtils.hasText(fileName)) {
            throw new SwValidationException("fileName is required for upload");
        }
        String resolvedCt = StringUtils.hasText(contentType) ? contentType.trim() : guessContentTypeFromName(fileName);
        if (resolvedCt == null || resolvedCt.isBlank()) {
            throw new SwValidationException("Could not determine contentType for upload: " + fileName);
        }
        validateContentType(resolvedCt);
        if (maxBytes > 0 && fileName.length() > 512) {
            // guard on metadata size
        }
        return resolvedCt;
    }

    private Mono<byte[]> aggregateContent(Flux<DataBuffer> content, long maxBytes) {
        return DataBufferUtils.join(content)
                .switchIfEmpty(Mono.error(new SwValidationException("Uploaded file is empty")))
                .flatMap(buffer -> {
                    int size = buffer.readableByteCount();
                    if (maxBytes > 0 && size > maxBytes) {
                        DataBufferUtils.release(buffer);
                        return Mono.error(new SwValidationException(
                                "Uploaded file exceeds max allowed size of " + maxBytes + " bytes"));
                    }
                    try {
                        byte[] bytes = new byte[size];
                        buffer.read(bytes);
                        return Mono.just(bytes);
                    } finally {
                        DataBufferUtils.release(buffer);
                    }
                });
    }

    private String decodeTextContent(String contentType, byte[] bytes) {
        String ct = contentType != null ? contentType.toLowerCase(Locale.ROOT) : "";
        if (ct.contains("pdf")) {
            throw new SwValidationException("PDF extraction not available in in-memory RAG slice; use text/markdown/html content.");
        }
        if (ct.contains("utf-16")) {
            return new String(bytes, java.nio.charset.StandardCharsets.UTF_16);
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private void validateContentType(String contentType) {
        if (!StringUtils.hasText(contentType)) {
            throw new SwValidationException("contentType is required");
        }
        String normalized = contentType.trim().toLowerCase(Locale.ROOT).split(";")[0].trim();
        Set<String> allowed = allowedContentTypes();
        if (!allowed.contains(normalized)) {
            throw new SwValidationException("Unsupported contentType for RAG ingestion: " + contentType);
        }
    }

    private Set<String> allowedContentTypes() {
        Set<String> base = new HashSet<>(Set.of(
                "text/plain",
                "text/markdown",
                "text/html",
                "application/json",
                "application/x-ndjson"
        ));
        if (ragProperties.ingest() != null && ragProperties.ingest().allowedContentTypes() != null) {
            for (String ct : ragProperties.ingest().allowedContentTypes()) {
                if (StringUtils.hasText(ct)) {
                    base.add(ct.trim().toLowerCase(Locale.ROOT).split(";")[0].trim());
                }
            }
        }
        return base;
    }

    private long maxFileSizeBytes() {
        if (ragProperties.ingest() != null && ragProperties.ingest().maxFileSizeBytes() > 0) {
            return ragProperties.ingest().maxFileSizeBytes();
        }
        return DEFAULT_MAX_FILE_SIZE_BYTES;
    }

    private String guessContentTypeFromName(String fileName) {
        if (fileName == null) {
            return null;
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".md") || lower.endsWith(".markdown")) return "text/markdown";
        if (lower.endsWith(".txt")) return "text/plain";
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "text/html";
        if (lower.endsWith(".json")) return "application/json";
        if (lower.endsWith(".pdf")) return "application/pdf";
        return null;
    }

    private List<StoredChunk> splitIntoChunks(String documentId, String content) {
        int chunkSize = ragProperties.chunking() != null && ragProperties.chunking().chunkSize() > 0
                ? ragProperties.chunking().chunkSize()
                : 1000;
        int overlap = ragProperties.chunking() != null
                ? Math.max(0, ragProperties.chunking().overlap())
                : 200;

        if (content.length() <= chunkSize) {
            return List.of(new StoredChunk(documentId + "-chunk-1", content.trim(), 0, 0, content.length()));
        }

        List<StoredChunk> chunks = new ArrayList<>();
        int start = 0;
        int index = 1;
        int chunkCountCeiling = content.length();
        int approxPage = 0;
        while (start < content.length()) {
            int end = Math.min(content.length(), start + chunkSize);
            String chunkText = content.substring(start, end).trim();
            if (!chunkText.isEmpty()) {
                int page = approxPage + pageEstimate(start, chunkCountCeiling);
                chunks.add(new StoredChunk(documentId + "-chunk-" + index++, chunkText, page, start, end));
            }
            if (end >= content.length()) {
                break;
            }
            start = Math.max(end - overlap, start + 1);
        }
        if (chunks.isEmpty()) {
            chunks.add(new StoredChunk(documentId + "-chunk-1", content.trim(), 0, 0, content.length()));
        }
        return chunks;
    }

    private Integer derivePageForChunk(StoredDocument doc, StoredChunk chunk) {
        if (doc.pageCount() != null && doc.pageCount() > 1 && chunk.startOffset() != null) {
            int bytes = doc.content() != null ? doc.content().length() : 0;
            if (bytes > 0) {
                double ratio = (double) chunk.startOffset() / (double) bytes;
                int page = (int) (ratio * doc.pageCount()) + 1;
                return Math.min(page, doc.pageCount());
            }
        }
        return chunk.page() != null && chunk.page() > 0 ? chunk.page() : null;
    }

    private Integer derivePageCount(String contentType, String content) {
        if (content == null) {
            return 1;
        }
        String ct = contentType != null ? contentType.toLowerCase(Locale.ROOT) : "";
        if (ct.contains("pdf")) {
            return null;
        }
        int charsPerPage = 3000;
        if (content.isEmpty()) {
            return 1;
        }
        return Math.max(1, (content.length() + charsPerPage - 1) / charsPerPage);
    }

    private int pageEstimate(int position, int total) {
        if (total <= 0) {
            return 0;
        }
        int charsPerPage = 3000;
        return position / charsPerPage;
    }

    private ScoredChunk scoreChunk(StoredDocument document, StoredChunk chunk, String question) {
        Set<String> queryTerms = tokenize(question);
        Set<String> chunkTerms = tokenize(chunk.content());
        long overlapCount = queryTerms.stream().filter(chunkTerms::contains).count();
        double densityBoost = chunk.content().toLowerCase(Locale.ROOT).contains(question.toLowerCase(Locale.ROOT)) ? 1.0d : 0.0d;
        double categoryBoost = 0.0d;
        double titleBoost = 0.0d;
        if (StringUtils.hasText(document.fileName())) {
            for (String t : queryTerms) {
                if (document.fileName().toLowerCase(Locale.ROOT).contains(t)) {
                    titleBoost += 0.5d;
                }
            }
        }
        double score = overlapCount + densityBoost + categoryBoost + titleBoost;
        return new ScoredChunk(document, chunk, score);
    }

    private Set<String> tokenize(String text) {
        String[] raw = text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+");
        Set<String> tokens = new HashSet<>();
        for (String token : raw) {
            if (token.length() >= 2) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    private boolean filterByTenant(StoredDocument document, String tenantId) {
        if (!StringUtils.hasText(tenantId)) {
            return true;
        }
        return tenantId.trim().equalsIgnoreCase(normalizeBlank(document.tenantId()));
    }

    private boolean filterByCategory(StoredDocument document, String category) {
        if (!StringUtils.hasText(category)) {
            return true;
        }
        return category.trim().equalsIgnoreCase(normalizeBlank(document.category()));
    }

    private String buildContext(List<ScoredChunk> scoredChunks) {
        StringBuilder context = new StringBuilder();
        for (ScoredChunk scored : scoredChunks) {
            context.append("[documentId=").append(scored.document().documentId())
                    .append(", fileName=").append(scored.document().fileName())
                    .append(", chunkId=").append(scored.chunk().chunkId())
                    .append(", score=").append(String.format(Locale.ROOT, "%.2f", scored.score()))
                    .append("]\n")
                    .append(scored.chunk().content())
                    .append("\n\n");
        }
        return context.toString().trim();
    }

    private String normalizeBlank(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private static String sha256Hex(byte[] bytes) {
        if (bytes == null) {
            return null;
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(bytes);
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            return null;
        }
    }

    record StoredDocument(
            String documentId,
            String fileName,
            String contentType,
            String source,
            String category,
            String tenantId,
            String content,
            List<StoredChunk> chunks,
            Long sizeBytes,
            Integer pageCount,
            String checksum,
            String status,
            Instant createdAt,
            Long sequence
    ) {
    }

    record StoredChunk(
            String chunkId,
            String content,
            Integer page,
            Integer startOffset,
            Integer endOffset
    ) {
        StoredChunk(String chunkId, String content) {
            this(chunkId, content, null, null, null);
        }
    }

    record ScoredChunk(
            StoredDocument document,
            StoredChunk chunk,
            Double score
    ) {
    }
}
