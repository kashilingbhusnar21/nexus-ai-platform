package com.nexusai.platform.rag.advanced;

import com.nexusai.platform.exception.SwValidationException;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Component
public class QueryRewriter {

    private static final String REWRITE_PROMPT_TEMPLATE = """
            You are a query rewriting assistant.
            Rewrite the user question into a single concise search query that is better suited for document retrieval.
            Preserve the core intent, remove conversational filler, and disambiguate when possible.
            Output ONLY the rewritten query on a single line with no extra text.

            Conversation history (may be empty):
            {history}

            User question:
            {question}

            Rewritten query:""";

    private final ChatClient.Builder chatClientBuilder;

    public QueryRewriter(ChatClient.Builder chatClientBuilder) {
        this.chatClientBuilder = chatClientBuilder;
    }

    public Mono<String> rewrite(String question, String historySummary) {
        if (!StringUtils.hasText(question)) {
            return Mono.error(new SwValidationException("question is required for rewrite"));
        }
        return Mono.fromCallable(() -> {
            String history = StringUtils.hasText(historySummary) ? historySummary.trim() : "(none)";
            String prompt = REWRITE_PROMPT_TEMPLATE
                    .replace("{history}", history)
                    .replace("{question}", question.trim());
            String result;
            try {
                result = chatClientBuilder.build()
                        .prompt()
                        .user(prompt)
                        .call()
                        .content();
            } catch (Exception e) {
                return question.trim();
            }
            if (result == null) {
                return question.trim();
            }
            result = result.strip();
            if (result.isEmpty()) {
                return question.trim();
            }
            int firstNewline = result.indexOf('\n');
            if (firstNewline > 0) {
                result = result.substring(0, firstNewline).trim();
            }
            return result.isEmpty() ? question.trim() : result;
        }).subscribeOn(Schedulers.boundedElastic())
                .onErrorResume(e -> Mono.just(question == null ? "" : question.trim()));
    }

    public Mono<List<String>> multiQuery(String question, int count) {
        int n = Math.max(2, Math.min(count, 8));
        if (!StringUtils.hasText(question)) {
            return Mono.error(new SwValidationException("question is required for multi-query"));
        }
        return Mono.fromCallable(() -> {
            String prompt = String.format(
                    "Generate %d distinct, well-phrased search queries that cover different angles of the user question below.%n"
                            + "Return one query per line and nothing else.%n%nUser question:%n%s",
                    n, question.trim()
            );
            String result;
            try {
                result = chatClientBuilder.build()
                        .prompt()
                        .user(prompt)
                        .call()
                        .content();
            } catch (Exception e) {
                return defaultMultiQueries(question.trim(), n);
            }
            List<String> out = new ArrayList<>();
            out.add(question.trim());
            if (result != null) {
                for (String line : result.split("\\R")) {
                    String trimmed = line.replaceFirst("^\\s*\\d+[.)\\-]\\s*", "").trim();
                    if (!trimmed.isEmpty() && !out.contains(trimmed)) {
                        out.add(trimmed);
                    }
                    if (out.size() >= n) {
                        break;
                    }
                }
            }
            while (out.size() < n) {
                out.add(question.trim() + " detail " + (out.size()));
            }
            return Collections.unmodifiableList(out.subList(0, n));
        }).subscribeOn(Schedulers.boundedElastic())
                .onErrorResume(e -> Mono.just(defaultMultiQueries(question.trim(), n)));
    }

    private List<String> defaultMultiQueries(String q, int n) {
        List<String> l = new ArrayList<>();
        l.add(q);
        for (int i = 1; i < n; i++) {
            l.add(q + " point " + i);
        }
        return Collections.unmodifiableList(l);
    }
}
