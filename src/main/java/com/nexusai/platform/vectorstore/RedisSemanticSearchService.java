package com.nexusai.platform.vectorstore;

import com.nexusai.platform.config.VectorStoreProperties;
import com.nexusai.platform.embedding.EmbeddingService;
import com.nexusai.platform.exception.SwValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.redis.RedisVectorStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import redis.clients.jedis.DefaultJedisClientConfig;
import redis.clients.jedis.RedisClient;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * {@link SemanticSearchService} backed by a Spring AI {@link RedisVectorStore} (RediSearch).
 *
 * <p>Activated by {@code vectorstore.redis.enabled=true}. The pool of Redis and Spring AI types is
 * confined to this class: callers keep working against the provider-neutral
 * {@link SemanticSearchService} contract.</p>
 */
@Slf4j
@Service
@ConditionalOnProperty(prefix = "vectorstore.redis", name = "enabled", havingValue = "true")
public class RedisSemanticSearchService implements SemanticSearchService {

    private static final int DEFAULT_TOP_K = 5;
    private static final int MAX_TOP_K = 50;
    private static final String TENANT_KEY = "tenantId";
    private static final List<String> DEFAULT_METADATA_FIELDS =
            List.of("tenantId", "category", "source", "documentId", "fileName");

    private final RedisClient redisClient;
    private final EmbeddingServiceEmbeddingModel embeddingModel;
    private final RedisVectorStore vectorStore;
    private final String indexName;
    private final String prefix;
    private final boolean initializeSchema;
    private final List<String> metadataFields;
    private final int defaultTopK;

    private final Object schemaMonitor = new Object();
    private volatile boolean schemaInitialized;

    public RedisSemanticSearchService(EmbeddingService embeddingService, VectorStoreProperties properties) {
        this.indexName = StringUtils.hasText(properties.indexName())
                ? properties.indexName() : RedisVectorStore.DEFAULT_INDEX_NAME;
        this.prefix = StringUtils.hasText(properties.prefix())
                ? properties.prefix() : RedisVectorStore.DEFAULT_PREFIX;
        this.initializeSchema = properties.initializeSchema();
        this.defaultTopK = properties.topKDefault() != null && properties.topKDefault() > 0
                ? Math.min(properties.topKDefault(), MAX_TOP_K) : DEFAULT_TOP_K;
        this.metadataFields = properties.metadataFields() == null || properties.metadataFields().isEmpty()
                ? DEFAULT_METADATA_FIELDS : List.copyOf(properties.metadataFields());
        this.redisClient = buildRedisClient(properties);
        this.embeddingModel = new EmbeddingServiceEmbeddingModel(embeddingService);
        this.vectorStore = RedisVectorStore.builder(redisClient, embeddingModel)
                .indexName(indexName)
                .prefix(prefix)
                .initializeSchema(initializeSchema)
                .metadataFields(toTagFields(this.metadataFields))
                .build();
    }

    @Override
    public Mono<Integer> index(List<VectorDocument> documents) {
        if (documents == null || documents.isEmpty()) {
            return Mono.error(new SwValidationException("At least one document is required for indexing"));
        }
        return Mono.fromCallable(() -> {
            ensureSchemaInitialized();
            List<Document> aiDocuments = new ArrayList<>(documents.size());
            for (VectorDocument document : documents) {
                aiDocuments.add(toDocument(document));
            }
            vectorStore.add(aiDocuments);
            return aiDocuments.size();
        }).subscribeOn(Schedulers.boundedElastic());
    }

    @Override
    public Mono<List<VectorSearchHit>> search(String query, int topK, String tenantId) {
        if (!StringUtils.hasText(query)) {
            return Mono.error(new SwValidationException("query is required for semantic search"));
        }
        int limit = topK > 0 ? Math.min(topK, MAX_TOP_K) : defaultTopK;
        return Mono.fromCallable(() -> {
            ensureSchemaInitialized();
            SearchRequest.Builder builder = SearchRequest.builder().query(query).topK(limit);
            applyTenantFilter(builder, tenantId);
            return toHits(vectorStore.similaritySearch(builder.build()));
        }).subscribeOn(Schedulers.boundedElastic());
    }

    @Override
    public Mono<Void> delete(List<String> ids) {
        return Mono.fromRunnable(() -> {
            ensureSchemaInitialized();
            if (ids == null || ids.isEmpty()) {
                clearAll();
                return;
            }
            vectorStore.delete(ids);
        }).subscribeOn(Schedulers.boundedElastic()).then();
    }

    @Override
    public Mono<VectorStoreDescriptor> describe() {
        return Mono.fromCallable(() -> {
            ensureSchemaInitialized();
            long count = vectorStore.count();
            return new VectorStoreDescriptor("redis-vector-store", indexName, embeddingModel.dimensions(),
                    count, schemaInitialized);
        }).subscribeOn(Schedulers.boundedElastic());
    }

    private void clearAll() {
        Set<String> keys = redisClient.keys(prefix + "*");
        if (keys != null && !keys.isEmpty()) {
            redisClient.del(keys.toArray(new String[0]));
        }
    }

    private Document toDocument(VectorDocument document) {
        if (document == null || !StringUtils.hasText(document.content())) {
            throw new SwValidationException("document content is required");
        }
        String id = StringUtils.hasText(document.id()) ? document.id() : UUID.randomUUID().toString();
        Map<String, Object> metadata = new LinkedHashMap<>();
        if (document.metadata() != null) {
            document.metadata().forEach((key, value) -> {
                if (key != null && value != null) {
                    // Values are stored as strings so declared TAG fields index consistently and
                    // metadata round-trips through the JSON document.
                    metadata.put(key, String.valueOf(value));
                }
            });
        }
        return Document.builder().id(id).text(document.content()).metadata(metadata).build();
    }

    private void applyTenantFilter(SearchRequest.Builder builder, String tenantId) {
        if (!StringUtils.hasText(tenantId) || !metadataFields.contains(TENANT_KEY)) {
            return;
        }
        builder.filterExpression(new Filter.Expression(
                Filter.ExpressionType.EQ,
                new Filter.Key(TENANT_KEY),
                new Filter.Value(tenantId.trim())));
    }

    private List<VectorSearchHit> toHits(List<Document> results) {
        List<VectorSearchHit> hits = new ArrayList<>(results.size());
        for (Document document : results) {
            hits.add(new VectorSearchHit(document.getId(), document.getText(), document.getScore(),
                    new LinkedHashMap<>(document.getMetadata())));
        }
        return hits;
    }

    /**
     * Create the RediSearch index on first use. Deferred (instead of at construction) so a Redis
     * outage during start-up does not prevent the application from booting, and retried on the next
     * call once Redis becomes reachable.
     */
    private void ensureSchemaInitialized() {
        if (!initializeSchema || schemaInitialized) {
            return;
        }
        synchronized (schemaMonitor) {
            if (schemaInitialized) {
                return;
            }
            vectorStore.afterPropertiesSet();
            schemaInitialized = true;
        }
    }

    private static List<RedisVectorStore.MetadataField> toTagFields(List<String> names) {
        List<RedisVectorStore.MetadataField> fields = new ArrayList<>(names.size());
        for (String name : names) {
            fields.add(RedisVectorStore.MetadataField.tag(name));
        }
        return fields;
    }

    private static RedisClient buildRedisClient(VectorStoreProperties properties) {
        DefaultJedisClientConfig.Builder config = DefaultJedisClientConfig.builder();
        if (StringUtils.hasText(properties.password())) {
            config.password(properties.password());
        }
        if (properties.database() > 0) {
            config.database(properties.database());
        }
        String host = StringUtils.hasText(properties.host()) ? properties.host() : "localhost";
        int port = properties.port() > 0 ? properties.port() : 6379;
        return RedisClient.builder()
                .hostAndPort(host, port)
                .clientConfig(config.build())
                .build();
    }
}
