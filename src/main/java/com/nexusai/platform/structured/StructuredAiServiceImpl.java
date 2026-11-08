package com.nexusai.platform.structured;

import com.nexusai.platform.config.AiProperties;
import com.nexusai.platform.dto.ClassifyRequest;
import com.nexusai.platform.dto.ClassifyResponse;
import com.nexusai.platform.dto.ExtractRequest;
import com.nexusai.platform.dto.ExtractResponse;
import com.nexusai.platform.dto.SummarizeRequest;
import com.nexusai.platform.dto.SummarizeResponse;
import com.nexusai.platform.exception.ErrorCode;
import com.nexusai.platform.exception.SwBpmJsonApiException;
import com.nexusai.platform.prompt.PromptResourceService;
import com.nexusai.platform.resilience.AiResilienceService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.core.ParameterizedTypeReference;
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
public class StructuredAiServiceImpl implements StructuredAiService {

    private final ChatClient.Builder chatClientBuilder;
    private final AiProperties aiProps;
    private final PromptResourceService prompts;
    private final AiResilienceService resilience;

    public StructuredAiServiceImpl(ChatClient.Builder chatClientBuilder,
                                   AiProperties aiProps,
                                   PromptResourceService prompts,
                                   AiResilienceService resilience) {
        this.chatClientBuilder = chatClientBuilder;
        this.aiProps = aiProps;
        this.prompts = prompts;
        this.resilience = resilience;
    }

    @Override
    public Mono<ExtractResponse> extract(ExtractRequest request) {
        return resilience.wrapLlmCall("structured.extract", () -> Mono.fromCallable(() -> {
            StopWatch sw = new StopWatch();
            sw.start();
            Map<String, Object> vars = new HashMap<>();
            vars.put("text", request.text());
            vars.put("entityType", request.entityType() != null ? request.entityType() : "Person, Company");
            String systemPrompt = prompts.resolve(PromptResourceService.EXTRACTION, vars);

            ParameterizedTypeReference<Map<String, Object>> typeRef =
                    new ParameterizedTypeReference<>() {};
            Map<String, Object> raw = chatClientBuilder.build()
                    .prompt()
                    .system(systemPrompt)
                    .user(request.text())
                    .call()
                    .entity(typeRef);

            sw.stop();
            long latency = sw.getTotalTimeMillis();

            ExtractResponse.Person person = mapPerson(raw);
            ExtractResponse.Company company = mapCompany(raw);
            String jsonOut = toJsonString(raw);

            log.debug("extract complete [latencyMs={}]", latency);
            return new ExtractResponse(person, company, jsonOut);
        }).subscribeOn(Schedulers.boundedElastic()), aiTimeoutMs())
                .onErrorMap(e -> !(e instanceof SwBpmJsonApiException), e ->
                        new SwBpmJsonApiException(ErrorCode.LLM_FAILURE,
                                "Failed to extract structured data: " + e.getMessage(), e) {
                        });
    }

    @Override
    public Mono<SummarizeResponse> summarize(SummarizeRequest request) {
        return resilience.wrapLlmCall("structured.summarize", () -> Mono.fromCallable(() -> {
            StopWatch sw = new StopWatch();
            sw.start();

            SummarizationMode mode = request.mode() != null ? request.mode() : SummarizationMode.SHORT;
            Map<String, Object> vars = new HashMap<>();
            vars.put("mode", mode.name());
            vars.put("text", request.text());
            vars.put("maxSentences", request.maxSentences() != null ? String.valueOf(request.maxSentences()) : "");
            vars.put("customInstructions", StringUtils.hasText(request.customInstructions())
                    ? request.customInstructions()
                    : "");
            String systemPrompt = prompts.resolve(PromptResourceService.SUMMARIZATION, vars);

            String content = chatClientBuilder.build()
                    .prompt()
                    .system(systemPrompt)
                    .user(request.text())
                    .call()
                    .content();

            sw.stop();
            long latency = sw.getTotalTimeMillis();

            SummarizeResponse response = buildSummarizeResponse(mode, content, request.text(), latency);
            log.debug("summarize complete [mode={}, latencyMs={}]", mode, latency);
            return response;
        }).subscribeOn(Schedulers.boundedElastic()), aiTimeoutMs())
                .onErrorMap(e -> !(e instanceof SwBpmJsonApiException), e ->
                        new SwBpmJsonApiException(ErrorCode.LLM_FAILURE,
                                "Failed to summarize text: " + e.getMessage(), e) {
                        });
    }

    @Override
    public Mono<ClassifyResponse> classify(ClassifyRequest request) {
        return resilience.wrapLlmCall("structured.classify", () -> Mono.fromCallable(() -> {
            StopWatch sw = new StopWatch();
            sw.start();

            Map<String, Object> vars = new HashMap<>();
            vars.put("text", request.text());
            vars.put("allowedCategories", request.allowedCategories() != null
                    ? String.join(", ", request.allowedCategories())
                    : "");
            String systemPrompt = prompts.resolve(PromptResourceService.CLASSIFICATION, vars);

            ParameterizedTypeReference<Map<String, Object>> typeRef =
                    new ParameterizedTypeReference<>() {};
            Map<String, Object> raw = chatClientBuilder.build()
                    .prompt()
                    .system(systemPrompt)
                    .user(request.text())
                    .call()
                    .entity(typeRef);

            sw.stop();
            long latency = sw.getTotalTimeMillis();

            ClassifyResponse response = mapClassify(raw, latency);
            log.debug("classify complete [category={}, confidence={}, latencyMs={}]",
                    response.category(), response.confidence(), latency);
            return response;
        }).subscribeOn(Schedulers.boundedElastic()), aiTimeoutMs())
                .onErrorMap(e -> !(e instanceof SwBpmJsonApiException), e ->
                        new SwBpmJsonApiException(ErrorCode.LLM_FAILURE,
                                "Failed to classify text: " + e.getMessage(), e) {
                        });
    }

    private long aiTimeoutMs() {
        AiProperties.Chat c = aiProps.chat();
        return c != null && c.timeoutMs() != null && c.timeoutMs() > 0 ? c.timeoutMs() : 0L;
    }

    private SummarizeResponse buildSummarizeResponse(SummarizationMode mode,
                                                      String content,
                                                      String originalText,
                                                      long latencyMs) {
        int originalLen = originalText != null ? originalText.length() : 0;
        int summaryLen = content != null ? content.length() : 0;

        return switch (mode) {
            case SHORT, DETAILED -> new SummarizeResponse(
                    content, mode, null, null, latencyMs, originalLen, summaryLen);
            case BULLET -> {
                List<String> bullets = parseBullets(content);
                yield new SummarizeResponse(
                        null, mode, bullets, null, latencyMs, originalLen, summaryLen);
            }
            case EXECUTIVE -> {
                SummarizeResponse.Executive exec = parseExecutive(content);
                yield new SummarizeResponse(
                        null, mode, null, exec, latencyMs, originalLen, summaryLen);
            }
        };
    }

    private List<String> parseBullets(String content) {
        if (content == null) {
            return new ArrayList<>();
        }
        List<String> out = new ArrayList<>();
        for (String line : content.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            if (trimmed.startsWith("- ")) trimmed = trimmed.substring(2);
            else if (trimmed.startsWith("• ")) trimmed = trimmed.substring(2);
            else if (trimmed.matches("^\\d+\\.\\s+.*")) {
                trimmed = trimmed.replaceFirst("^\\d+\\.\\s+", "");
            }
            if (!trimmed.isEmpty()) out.add(trimmed);
        }
        if (out.isEmpty()) out.add(content.trim());
        return out;
    }

    private SummarizeResponse.Executive parseExecutive(String content) {
        if (content == null || content.isBlank()) {
            return new SummarizeResponse.Executive("", "", "", "");
        }
        Map<String, StringBuilder> sections = new HashMap<>();
        String current = "context";
        sections.put(current, new StringBuilder());
        for (String line : content.split("\n")) {
            String lower = line.toLowerCase().trim();
            if (lower.startsWith("context:") || lower.startsWith("**context**")) {
                current = "context";
                sections.putIfAbsent(current, new StringBuilder());
                appendSection(sections, current, stripLabel(line));
            } else if (lower.startsWith("key findings") || lower.startsWith("**key findings")) {
                current = "keyFindings";
                sections.putIfAbsent(current, new StringBuilder());
                appendSection(sections, current, stripLabel(line));
            } else if (lower.startsWith("recommendations") || lower.startsWith("**recommendations")) {
                current = "recommendations";
                sections.putIfAbsent(current, new StringBuilder());
                appendSection(sections, current, stripLabel(line));
            } else if (lower.startsWith("decision required") || lower.startsWith("**decision required")) {
                current = "decisionRequired";
                sections.putIfAbsent(current, new StringBuilder());
                appendSection(sections, current, stripLabel(line));
            } else {
                appendSection(sections, current, line);
            }
        }
        return new SummarizeResponse.Executive(
                trimOrEmpty(sections, "context"),
                trimOrEmpty(sections, "keyFindings"),
                trimOrEmpty(sections, "recommendations"),
                trimOrEmpty(sections, "decisionRequired")
        );
    }

    private static void appendSection(Map<String, StringBuilder> sections, String key, String line) {
        StringBuilder sb = sections.computeIfAbsent(key, k -> new StringBuilder());
        if (sb.length() > 0) sb.append('\n');
        sb.append(line);
    }

    private static String trimOrEmpty(Map<String, StringBuilder> sections, String key) {
        StringBuilder sb = sections.get(key);
        if (sb == null) return "";
        return sb.toString().trim();
    }

    private static String stripLabel(String line) {
        int idx = line.indexOf(':');
        if (idx >= 0 && idx < line.length() - 1) {
            return line.substring(idx + 1).trim();
        }
        return line.trim();
    }

    private ClassifyResponse mapClassify(Map<String, Object> raw, long latencyMs) {
        String category = safeStr(raw, "category", "UNCATEGORIZED");
        String priorityStr = safeStr(raw, "priority", "MEDIUM");
        ClassifyResponse.Priority priority;
        try {
            priority = ClassifyResponse.Priority.valueOf(priorityStr.toUpperCase());
        } catch (IllegalArgumentException e) {
            priority = ClassifyResponse.Priority.MEDIUM;
        }
        Double confidence = safeDbl(raw, "confidence", 0.0);
        String sentiment = safeStr(raw, "sentiment", null);
        String reasoning = safeStr(raw, "reasoning", null);
        return new ClassifyResponse(category, priority, confidence, sentiment, latencyMs, reasoning);
    }

    private ExtractResponse.Person mapPerson(Map<String, Object> raw) {
        Object p = raw.get("person");
        if (!(p instanceof Map)) {
            String name = safeStr(raw, "name", null);
            if (name == null) return null;
            return new ExtractResponse.Person(name,
                    safeInt(raw, "age"),
                    safeStr(raw, "profession", null),
                    safeStr(raw, "email", null),
                    safeStr(raw, "phone", null),
                    null);
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> pm = (Map<String, Object>) p;
        ExtractResponse.Address addr = mapAddress(pm.get("address"));
        return new ExtractResponse.Person(
                safeStr(pm, "name", null),
                safeInt(pm, "age"),
                safeStr(pm, "profession", null),
                safeStr(pm, "email", null),
                safeStr(pm, "phone", null),
                addr
        );
    }

    private ExtractResponse.Company mapCompany(Map<String, Object> raw) {
        Object c = raw.get("company");
        if (!(c instanceof Map)) return null;
        @SuppressWarnings("unchecked")
        Map<String, Object> cm = (Map<String, Object>) c;
        ExtractResponse.Address hq = mapAddress(cm.get("headquarters"));
        return new ExtractResponse.Company(
                safeStr(cm, "name", null),
                safeStr(cm, "industry", null),
                safeStr(cm, "website", null),
                hq
        );
    }

    private ExtractResponse.Address mapAddress(Object o) {
        if (!(o instanceof Map)) return null;
        @SuppressWarnings("unchecked")
        Map<String, Object> a = (Map<String, Object>) o;
        return new ExtractResponse.Address(
                safeStr(a, "street", null),
                safeStr(a, "city", null),
                safeStr(a, "state", null),
                safeStr(a, "postalCode", safeStr(a, "zip", null)),
                safeStr(a, "country", null)
        );
    }

    private static String safeStr(Map<String, Object> m, String key, String def) {
        Object v = m.get(key);
        if (v == null) return def;
        String s = v.toString().trim();
        return s.isEmpty() ? def : s;
    }

    private static Integer safeInt(Map<String, Object> m, String key) {
        Object v = m.get(key);
        if (v == null) return null;
        if (v instanceof Number n) return n.intValue();
        try {
            String s = v.toString().trim();
            if (s.isEmpty()) return null;
            return Integer.parseInt(s.replaceAll("[^0-9-]", ""));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Double safeDbl(Map<String, Object> m, String key, double def) {
        Object v = m.get(key);
        if (v == null) return def;
        if (v instanceof Number n) return n.doubleValue();
        try {
            String s = v.toString().trim();
            if (s.isEmpty()) return def;
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static String toJsonString(Map<String, Object> raw) {
        try {
            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            return mapper.writeValueAsString(raw);
        } catch (Exception e) {
            return raw != null ? raw.toString() : "{}";
        }
    }
}
