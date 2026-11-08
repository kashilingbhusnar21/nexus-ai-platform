package com.nexusai.platform.rag.advanced;

import com.nexusai.platform.config.RagProperties;
import com.nexusai.platform.dto.RagQueryRequest;
import com.nexusai.platform.dto.RagQueryResponse;
import com.nexusai.platform.dto.RagUploadResponse;
import com.nexusai.platform.memory.ConversationMemoryService;
import com.nexusai.platform.model.ChatMessage;
import com.nexusai.platform.prompt.PromptResourceService;
import com.nexusai.platform.rag.RagService;
import com.nexusai.platform.resilience.AiResilienceService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.core.annotation.Order;
import org.springframework.http.codec.multipart.FilePart;
import org.springframework.stereotype.Service;
import org.springframework.util.StopWatch;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@Order(0)
public class AdvancedRagService {

    private static final String NO_DATA_PHRASE = "Sufficient information was not found in the retrieved documents.";

    private final RagService ragService;
    private final QueryRewriter queryRewriter;
    private final Reranker reranker;
    private final ContextCompressor compressor;
    private final ConversationMemoryService memoryService;
    private final RagProperties ragProperties;
    private final ChatClient.Builder chatClientBuilder;
    private final PromptResourceService prompts;
    private final AiResilienceService resilience;

    public AdvancedRagService(RagService ragService,
                              QueryRewriter queryRewriter,
                              Reranker reranker,
                              ContextCompressor compressor,
                              ConversationMemoryService memoryService,
                              RagProperties ragProperties,
                              ChatClient.Builder chatClientBuilder,
                              PromptResourceService prompts,
                              AiResilienceService resilience) {
        this.ragService = ragService;
        this.queryRewriter = queryRewriter;
        this.reranker = reranker;
        this.compressor = compressor;
        this.memoryService = memoryService;
        this.ragProperties = ragProperties;
        this.chatClientBuilder = chatClientBuilder;
        this.prompts = prompts;
        this.resilience = resilience;
    }

    public Mono<RagQueryResponse> advancedQuery(RagQueryRequest request) {
        StopWatch sw = new StopWatch();
        sw.start();
        boolean rewrite = isAdv().queryRewriteEnabled();
        boolean multi = isAdv().multiQueryEnabled();
        boolean rerank = isAdv().rerankEnabled();
        boolean compress = isAdv().contextCompressionEnabled();
        boolean conversational = isAdv().conversationalEnabled() && StringUtils.hasText(request.conversationId());

        Mono<String> convSummaryMono = conversational
                ? memoryService.history(request.conversationId(), 6)
                        .map(this::summarizeHistory)
                        .defaultIfEmpty("")
                : Mono.just("");

        Mono<RagQueryResponse> baseMono = convSummaryMono
                .flatMap(historySummary -> {
                    Mono<String> rewriteMono = rewrite
                            ? queryRewriter.rewrite(request.question(), historySummary)
                            : Mono.just(request.question());

                    return rewriteMono.flatMap(rewrittenQ -> {
                        String retrievalQuery = rewrittenQ != null ? rewrittenQ : request.question();

                        Mono<List<RagQueryResponse.Source>> retrievalMono;
                        if (multi) {
                            int n = isAdv().multiQueryCount();
                            retrievalMono = queryRewriter.multiQuery(retrievalQuery, n)
                                    .flatMapMany(Flux::fromIterable)
                                    .concatMap(q -> runRetrievalOnly(request, q))
                                    .reduce(new ArrayList<RagQueryResponse.Source>(), (all, part) -> {
                                        all.addAll(part);
                                        return all;
                                    });
                        } else {
                            retrievalMono = runRetrievalOnly(request, retrievalQuery);
                        }

                        return retrievalMono.flatMap(sources -> {
                            List<RagQueryResponse.Source> post = sources;
                            if (rerank) {
                                post = reranker.rerank(retrievalQuery, sources, isAdv().rerankTopN());
                            }
                            String builtContext;
                            if (compress) {
                                List<String> chunks = new ArrayList<>();
                                for (RagQueryResponse.Source s : post) {
                                    if (StringUtils.hasText(s.snippet())) {
                                        chunks.add(s.snippet());
                                    }
                                }
                                builtContext = compressor.compress(chunks, isAdv().contextCompressionTargetChars());
                            } else {
                                builtContext = stitchContext(post);
                            }
                            String topK = request.topK() != null
                                    ? request.topK().toString()
                                    : (ragProperties.topKDefault() != null ? ragProperties.topKDefault().toString() : "5");
                            return Mono.just(new Intermediate(post, builtContext, rewrittenQ, conversational, topK));
                        });
                    });
                })
                .flatMap(inter -> generateAnswerWithSynthesis(request, inter));

        return baseMono.map(resp -> {
            sw.stop();
            return resp;
        });
    }

    public Mono<RagUploadResponse> uploadViaRagService(FilePart filePart,
                                                       String source,
                                                       String category,
                                                       String tenantId) {
        return ragService.ingestUploadedDocument(filePart, source, category, tenantId);
    }

    public Flux<RagQueryResponse.Source> explainTopSources(RagQueryRequest request) {
        return runRetrievalOnly(request, request.question()).flatMapMany(Flux::fromIterable);
    }

    private RagProperties.Advanced isAdv() {
        if (ragProperties.advanced() != null) {
            return ragProperties.advanced();
        }
        return new RagProperties.Advanced(false, false, 3, false, null, 10, false, 4000, false);
    }

    private String summarizeHistory(List<ChatMessage> history) {
        if (history == null || history.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        int limit = Math.min(history.size(), 6);
        for (int i = Math.max(0, history.size() - limit); i < history.size(); i++) {
            ChatMessage m = history.get(i);
            sb.append(m.role()).append(": ").append(m.content()).append('\n');
        }
        return sb.toString().trim();
    }

    private Mono<List<RagQueryResponse.Source>> runRetrievalOnly(RagQueryRequest base, String retrievalQuery) {
        int topK = base.topK() != null
                ? base.topK()
                : (ragProperties.topKDefault() != null ? ragProperties.topKDefault() : 5);
        RagQueryRequest enriched = new RagQueryRequest(
                retrievalQuery,
                topK,
                null,
                base.category(),
                base.tenantId()
        );
        return ragService.query(enriched)
                .map(resp -> resp.sources() != null ? resp.sources() : List.<RagQueryResponse.Source>of())
                .onErrorResume(e -> Mono.just(List.<RagQueryResponse.Source>of()));
    }

    private String stitchContext(List<RagQueryResponse.Source> sources) {
        if (sources == null || sources.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (RagQueryResponse.Source s : sources) {
            sb.append("[documentId=").append(s.documentId())
                    .append(", fileName=").append(s.fileName())
                    .append(", page=").append(s.page())
                    .append(", score=").append(String.format("%.2f", s.score() != null ? s.score() : 0.0d))
                    .append("]\n");
            if (StringUtils.hasText(s.snippet())) {
                sb.append(s.snippet()).append("\n\n");
            }
        }
        return sb.toString().trim();
    }

    private Mono<RagQueryResponse> generateAnswerWithSynthesis(RagQueryRequest request, Intermediate inter) {
        if (inter.sources().isEmpty()) {
            return Mono.just(new RagQueryResponse(
                    NO_DATA_PHRASE,
                    List.of(),
                    0L,
                    0L,
                    new RagQueryResponse.Metadata(0,
                            Integer.parseInt(inter.topK()),
                            inter.rewritten(),
                            inter.conversational(),
                            isAdv().reranker())
            ));
        }
        return resilience.wrapLlmCall("rag.advanced.synthesize", () -> Mono.fromCallable(() -> {
            StopWatch generationWatch = new StopWatch();
            generationWatch.start();
            String answer = synthesizeAnswer(inter.context(), request.question());
            generationWatch.stop();
            List<RagQueryResponse.Source> trimmed = inter.sources();
            return new RagQueryResponse(
                    answer,
                    trimmed,
                    generationWatch.getTotalTimeMillis(),
                    generationWatch.getTotalTimeMillis(),
                    new RagQueryResponse.Metadata(inter.sources().size(),
                            Integer.parseInt(inter.topK()),
                            inter.rewritten(),
                            inter.conversational(),
                            isAdv().reranker())
            );
        }).subscribeOn(Schedulers.boundedElastic()));
    }

    private String synthesizeAnswer(String context, String question) {
        String systemPrompt = prompts.resolve(PromptResourceService.RAG_SYSTEM, Map.of(
                "context", context,
                "question", question,
                "noDataPhrase", NO_DATA_PHRASE
        ));
        ChatClient chatClient = chatClientBuilder.build();
        String answer = chatClient.prompt()
                .system(systemPrompt)
                .user(question)
                .call()
                .content();
        return StringUtils.hasText(answer) ? answer : NO_DATA_PHRASE;
    }

    private record Intermediate(
            List<RagQueryResponse.Source> sources,
            String context,
            String rewritten,
            boolean conversational,
            String topK
    ) {
    }
}
