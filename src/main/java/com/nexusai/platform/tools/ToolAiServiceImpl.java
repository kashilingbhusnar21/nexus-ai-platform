package com.nexusai.platform.tools;

import com.nexusai.platform.config.AiProperties;
import com.nexusai.platform.dto.ToolChatRequest;
import com.nexusai.platform.dto.ToolChatResponse;
import com.nexusai.platform.exception.ErrorCode;
import com.nexusai.platform.exception.SwBpmJsonApiException;
import com.nexusai.platform.prompt.PromptResourceService;
import com.nexusai.platform.resilience.AiResilienceService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.mcp.SyncMcpToolCallbackProvider;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StopWatch;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class ToolAiServiceImpl implements ToolAiService {

    private final ChatClient.Builder chatClientBuilder;
    private final AiProperties aiProps;
    private final PromptResourceService prompts;
    private final ToolExecutionTracker tracker;
    private final CalculatorTool calculator;
    private final WeatherTool weather;
    private final DateTimeTool dateTime;
    private final CustomerServiceTool customerService;
    private final ProductSearchTool productSearch;
    private final ObjectProvider<SyncMcpToolCallbackProvider> mcpToolCallbacks;
    private final AiResilienceService resilience;

    public ToolAiServiceImpl(ChatClient.Builder chatClientBuilder,
                             AiProperties aiProps,
                             PromptResourceService prompts,
                             ToolExecutionTracker tracker,
                             CalculatorTool calculator,
                             WeatherTool weather,
                             DateTimeTool dateTime,
                             CustomerServiceTool customerService,
                             ProductSearchTool productSearch,
                             ObjectProvider<SyncMcpToolCallbackProvider> mcpToolCallbacks,
                             AiResilienceService resilience) {
        this.chatClientBuilder = chatClientBuilder;
        this.aiProps = aiProps;
        this.prompts = prompts;
        this.tracker = tracker;
        this.calculator = calculator;
        this.weather = weather;
        this.dateTime = dateTime;
        this.customerService = customerService;
        this.productSearch = productSearch;
        this.mcpToolCallbacks = mcpToolCallbacks;
        this.resilience = resilience;
    }

    @Override
    public Mono<ToolChatResponse> chatWithTools(ToolChatRequest req) {
        return resilience.wrapOnce("tools.chat", () -> Mono.fromCallable(() -> {
            tracker.drainAndClear();
            StopWatch sw = new StopWatch();
            sw.start();

            int maxToolCalls = req.maxToolCalls() != null ? req.maxToolCalls() : 5;
            String systemPrompt = buildSystemPrompt(req, maxToolCalls);
            String model = modelOrDefault(req);

            ToolCallback[] mcpCallbacks = mcpToolCallbacks();
            if (mcpCallbacks.length > 0) {
                log.debug("Registering {} MCP tool callback(s) alongside local tools", mcpCallbacks.length);
            }

            ChatClient.ChatClientRequestSpec request = chatClientBuilder.build()
                    .prompt()
                    .system(systemPrompt)
                    .user(req.message())
                    .tools(calculator, weather, dateTime, customerService, productSearch, mcpCallbacks);

            String answer = request.call().content();

            sw.stop();
            long latencyMs = sw.getTotalTimeMillis();

            List<ToolExecutionTracker.ToolCallRecord> raw = tracker.drainAndClear();
            List<ToolChatResponse.ToolCallRecord> audits = new ArrayList<>(raw.size());
            for (ToolExecutionTracker.ToolCallRecord r : raw) {
                boolean isError = r.resultJson() != null && r.resultJson().contains("\"error\":\"");
                audits.add(new ToolChatResponse.ToolCallRecord(
                        r.sequence(),
                        r.toolName(),
                        r.argumentsJson(),
                        isError ? null : r.resultJson(),
                        r.durationMs(),
                        isError ? r.resultJson() : null
                ));
            }
            int toolCallCount = audits.size();
            log.info("tools chat complete [toolCallCount={}, latencyMs={}, maxToolCallsCap={}]",
                    toolCallCount, latencyMs, maxToolCalls);

            return new ToolChatResponse(
                    answer,
                    req.conversationId(),
                    model,
                    latencyMs,
                    toolCallCount,
                    audits.isEmpty() ? null : audits,
                    null
            );
        })
                .subscribeOn(Schedulers.boundedElastic()), aiTimeoutMs())
                .onErrorMap(e -> !(e instanceof SwBpmJsonApiException), e ->
                        new SwBpmJsonApiException(ErrorCode.TOOL_FAILURE,
                                "Tool-enabled chat failed: " + e.getMessage(), e) {
                        });
    }

    private long aiTimeoutMs() {
        AiProperties.Chat c = aiProps != null ? aiProps.chat() : null;
        return c != null && c.timeoutMs() != null && c.timeoutMs() > 0 ? c.timeoutMs() : 0L;
    }

    private String buildSystemPrompt(ToolChatRequest req, int maxToolCalls) {
        String base = req.systemPrompt();
        if (!StringUtils.hasText(base)) {
            try {
                Map<String, Object> vars = new HashMap<>();
                vars.put("systemPrompt", "You are a tool-augmented AI assistant. Use the available tools to retrieve real-time information or perform allowlisted operations whenever the user's question requires precise numeric computation, weather data, dates/time, customer records, or product catalog lookups. NEVER fabricate customer data, prices, weather, or calculations. ALWAYS call the relevant tool before answering such questions. Be concise and cite tool results when helpful.");
                vars.put("context", "Max tool calls per request cap: " + maxToolCalls + ". Available categories: calculator, weather, datetime, customer (allowlisted IDs + keyword search cap 10), product (allowlisted ID + keyword search cap 20).");
                vars.put("userMessage", "");
                base = prompts.resolve(PromptResourceService.CHAT_SYSTEM, vars);
            } catch (Exception ignore) {
                base = "You are a tool-augmented AI assistant. Max tool calls cap: " + maxToolCalls + ".";
            }
        }
        return base + "\n\n[Tool Execution Policy] MAX TOOL CALLS THIS REQUEST: " + maxToolCalls
                + ". You MUST stop invoking tools once this limit is reached and answer based on the tool results you already have.";
    }

    private String modelOrDefault(ToolChatRequest req) {
        if (aiProps != null && aiProps.chat() != null && StringUtils.hasText(aiProps.chat().model())) {
            return aiProps.chat().model();
        }
        return "gemini-2.5-flash";
    }

    private ToolCallback[] mcpToolCallbacks() {
        SyncMcpToolCallbackProvider provider = mcpToolCallbacks.getIfAvailable();
        if (provider == null) {
            return new ToolCallback[0];
        }
        try {
            ToolCallback[] callbacks = provider.getToolCallbacks();
            return callbacks != null ? callbacks : new ToolCallback[0];
        } catch (RuntimeException e) {
            log.warn("MCP tool discovery unavailable, continuing with local tools only: {}", e.getMessage());
            return new ToolCallback[0];
        }
    }
}
