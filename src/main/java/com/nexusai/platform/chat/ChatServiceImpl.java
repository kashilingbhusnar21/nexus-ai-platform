package com.nexusai.platform.chat;

import com.nexusai.platform.config.AiProperties;
import com.nexusai.platform.dto.ChatRequest;
import com.nexusai.platform.dto.ChatResponse;
import com.nexusai.platform.dto.ConversationSummaryResponse;
import com.nexusai.platform.dto.StreamingChunkResponse;
import com.nexusai.platform.exception.ErrorCode;
import com.nexusai.platform.exception.SwBpmJsonApiException;
import com.nexusai.platform.exception.SwResourceNotFoundException;
import com.nexusai.platform.memory.ConversationMemoryService;
import com.nexusai.platform.model.ChatMessage;
import com.nexusai.platform.model.ChatRole;
import com.nexusai.platform.prompt.PromptResourceService;
import com.nexusai.platform.resilience.AiResilienceService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.stereotype.Service;
import org.springframework.util.StopWatch;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

@Slf4j
@Service
public class ChatServiceImpl implements ChatService {

    private final ChatClient.Builder chatClientBuilder;
    private final AiProperties aiProps;
    private final ConversationMemoryService memory;
    private final PromptResourceService prompts;
    private final AiResilienceService resilience;

    public ChatServiceImpl(ChatClient.Builder chatClientBuilder,
                           AiProperties aiProps,
                           ConversationMemoryService memory,
                           PromptResourceService prompts,
                           AiResilienceService resilience) {
        this.chatClientBuilder = chatClientBuilder;
        this.aiProps = aiProps;
        this.memory = memory;
        this.prompts = prompts;
        this.resilience = resilience;
    }

    @Override
    public Mono<ChatResponse> chat(ChatRequest request) {
        String requestedId = (request.conversationId() != null && !request.conversationId().isBlank())
                ? request.conversationId()
                : UUID.randomUUID().toString();
        return memory.getOrCreate(requestedId, null)
                .flatMap(conv -> memory.history(conv.id(), Integer.MAX_VALUE)
                        .flatMap(history -> callModel(request, conv.id(), history)
                                .flatMap(result -> memory.append(conv.id(), new ChatMessage(ChatRole.USER, request.message(), null))
                                        .then(memory.append(conv.id(), new ChatMessage(ChatRole.ASSISTANT, result.content(), null))
                                                .thenReturn(new ChatResponse(
                                                        result.content(),
                                                        conv.id(),
                                                        modelOrDefault(request.model()),
                                                        result.latencyMs(),
                                                        result.usage(),
                                                        buildHistory(history, request.message(), result.content())
                                                ))))))
                .onErrorMap(e -> !(e instanceof SwBpmJsonApiException), e ->
                        new SwBpmJsonApiException(ErrorCode.LLM_FAILURE, "Failed to process chat request: " + e.getMessage(), e) {
                        });
    }

    @Override
    public Flux<StreamingChunkResponse> stream(ChatRequest request) {
        String requestedId = (request.conversationId() != null && !request.conversationId().isBlank())
                ? request.conversationId()
                : UUID.randomUUID().toString();
        return memory.getOrCreate(requestedId, null)
                .flatMapMany(conv -> memory.history(conv.id(), Integer.MAX_VALUE)
                        .flatMapMany(history -> {
                            StringBuilder accumulator = new StringBuilder();
                            AtomicLong seq = new AtomicLong(0);
                            return streamModel(request, conv.id(), history, accumulator, seq)
                                    .concatWith(Mono.defer(() -> persistStreamedTurn(conv.id(), request, accumulator.toString())));
                        }))
                .onErrorResume(e -> Flux.error(e instanceof SwBpmJsonApiException ? e :
                        new SwBpmJsonApiException(ErrorCode.LLM_FAILURE, "Failed to stream chat request: " + e.getMessage(), e) {
                        }));
    }

    @Override
    public Mono<ConversationSummaryResponse> createConversation(CreateConversationRequest req) {
        String title = req != null ? req.title() : null;
        String userId = req != null ? req.userIdNullable() : null;
        String id = UUID.randomUUID().toString();
        return memory.getOrCreate(id, userId)
                .then(memory.getSummary(id));
    }

    @Override
    public Mono<ConversationSummaryResponse> getConversation(String conversationId) {
        return memory.getSummary(conversationId)
                .switchIfEmpty(Mono.error(new SwResourceNotFoundException("Conversation not found: " + conversationId)));
    }

    @Override
    public Mono<Void> deleteConversation(String conversationId) {
        return memory.delete(conversationId);
    }

    private Mono<ModelCallResult> callModel(ChatRequest request, String convId, List<ChatMessage> history) {
        return resilience.wrapLlmCall("chat.completion", () -> Mono.fromCallable(() -> {
            String systemPrompt = buildSystemPrompt(request);
            String userPrompt = buildUserPromptWithHistory(request.message(), history);
            ChatClient.ChatClientRequestSpec spec = chatClientBuilder.build()
                    .prompt()
                    .system(systemPrompt)
                    .user(userPrompt);
            ChatOptions.Builder<?> options = chatOptions(request);
            if (options != null) {
                spec = spec.options(options);
            }
            StopWatch sw = new StopWatch();
            sw.start();
            org.springframework.ai.chat.model.ChatResponse response = spec.call().chatResponse();
            sw.stop();
            String content = response != null && response.getResult() != null
                    ? response.getResult().getOutput().getText()
                    : null;
            TokenCounts tokens = extractUsage(response);
            return new ModelCallResult(content, sw.getTotalTimeMillis(),
                    tokens.prompt(), tokens.completion(), tokens.total());
        }).subscribeOn(Schedulers.boundedElastic()), aiTimeoutMs());
    }

    private Flux<StreamingChunkResponse> streamModel(ChatRequest request, String conversationId,
                                                     List<ChatMessage> history, StringBuilder accumulator,
                                                     AtomicLong seq) {
        ChatClient.ChatClientRequestSpec spec = chatClientBuilder.build()
                .prompt()
                .system(buildSystemPrompt(request))
                .user(buildUserPromptWithHistory(request.message(), history));
        ChatOptions.Builder<?> options = chatOptions(request);
        if (options != null) {
            spec = spec.options(options);
        }
        ChatClient.ChatClientRequestSpec finalSpec = spec;
        return resilience.wrapStream("chat.stream",
                        () -> finalSpec.stream().content().subscribeOn(Schedulers.boundedElastic()),
                        aiTimeoutMs())
                .map(chunk -> {
                    accumulator.append(chunk);
                    return new StreamingChunkResponse(conversationId, seq.incrementAndGet(), chunk, false, null);
                })
                .concatWith(Mono.fromSupplier(() ->
                        new StreamingChunkResponse(conversationId, seq.incrementAndGet(), "", true, "stop")));
    }

    private long aiTimeoutMs() {
        AiProperties.Chat c = aiProps.chat();
        return c != null && c.timeoutMs() != null && c.timeoutMs() > 0 ? c.timeoutMs() : 0L;
    }

    private Mono<StreamingChunkResponse> persistStreamedTurn(String convId, ChatRequest request, String assistantContent) {
        // Persist the full turn (user + assistant) once the stream has completed.
        return memory.append(convId, new ChatMessage(ChatRole.USER, request.message(), null))
                .then(memory.append(convId, new ChatMessage(ChatRole.ASSISTANT, assistantContent, null)))
                .then(Mono.empty());
    }

    /**
     * Builds request-level options (temperature/maxTokens/model) only when supplied.
     * Spring AI merges these onto the model's default options, so the configured
     * model/other defaults are preserved. Returns {@code null} when nothing to override.
     */
    private ChatOptions.Builder<?> chatOptions(ChatRequest request) {
        boolean hasModel = request.model() != null && !request.model().isBlank();
        if (request.temperature() == null && request.maxTokens() == null && !hasModel) {
            return null;
        }
        ChatOptions.Builder<?> builder = ChatOptions.builder();
        if (hasModel) {
            builder = builder.model(request.model().trim());
        }
        if (request.temperature() != null) {
            builder = builder.temperature(request.temperature());
        }
        if (request.maxTokens() != null) {
            builder = builder.maxTokens(request.maxTokens());
        }
        return builder;
    }

    private TokenCounts extractUsage(org.springframework.ai.chat.model.ChatResponse response) {
        if (response == null || response.getMetadata() == null) {
            return TokenCounts.EMPTY;
        }
        Usage usage = response.getMetadata().getUsage();
        if (usage == null) {
            return TokenCounts.EMPTY;
        }
        return new TokenCounts(
                toLong(usage.getPromptTokens()),
                toLong(usage.getCompletionTokens()),
                toLong(usage.getTotalTokens()));
    }

    private static Long toLong(Integer value) {
        return value != null ? value.longValue() : 0L;
    }

    private String buildSystemPrompt(ChatRequest request) {
        if (request.systemPrompt() != null && !request.systemPrompt().isBlank()) {
            return prompts.resolve(PromptResourceService.CHAT_SYSTEM, Map.of(
                    "systemPrompt", request.systemPrompt(),
                    "context", "",
                    "userMessage", request.message()
            ));
        }
        return prompts.resolve(PromptResourceService.CHAT_SYSTEM, Map.of(
                "systemPrompt", "",
                "context", "",
                "userMessage", request.message()
        ));
    }

    private String buildUserPromptWithHistory(String currentMessage, List<ChatMessage> history) {
        if (history == null || history.isEmpty()) {
            return currentMessage;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Previous conversation history:\n");
        for (ChatMessage msg : history) {
            String role = switch (msg.role()) {
                case USER -> "USER";
                case ASSISTANT -> "ASSISTANT";
                case SYSTEM -> "SYSTEM";
                case TOOL -> "TOOL";
            };
            sb.append(role).append(": ").append(msg.content()).append('\n');
        }
        sb.append("\nCurrent user message: ").append(currentMessage);
        return sb.toString();
    }

    private String modelOrDefault(String requestModel) {
        if (requestModel != null && !requestModel.isBlank()) {
            return requestModel;
        }
        AiProperties.Chat c = aiProps.chat();
        if (c != null && c.model() != null && !c.model().isBlank()) {
            return c.model();
        }
        return null;
    }

    /**
     * Builds the slim history returned to clients: the prior turns plus the user and assistant
     * messages of the turn just completed, mirroring what has been persisted for the conversation.
     */
    private List<ChatResponse.ChatMessageSlim> buildHistory(List<ChatMessage> priorHistory,
                                                            String userMessage, String assistantMessage) {
        List<ChatResponse.ChatMessageSlim> messages = new ArrayList<>();
        if (priorHistory != null) {
            for (ChatMessage message : priorHistory) {
                messages.add(new ChatResponse.ChatMessageSlim(message.role().name(), message.content()));
            }
        }
        messages.add(new ChatResponse.ChatMessageSlim(ChatRole.USER.name(), userMessage));
        messages.add(new ChatResponse.ChatMessageSlim(ChatRole.ASSISTANT.name(), assistantMessage));
        return messages;
    }

    private record ModelCallResult(String content, long latencyMs,
                                   Long promptTokens, Long completionTokens, Long totalTokens) {
        ChatResponse.TokenUsage usage() {
            return new ChatResponse.TokenUsage(promptTokens, completionTokens, totalTokens);
        }
    }

    private record TokenCounts(Long prompt, Long completion, Long total) {
        static final TokenCounts EMPTY = new TokenCounts(0L, 0L, 0L);
    }
}
