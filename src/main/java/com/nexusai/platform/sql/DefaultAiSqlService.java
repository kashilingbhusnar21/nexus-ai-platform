package com.nexusai.platform.sql;

import com.nexusai.platform.config.AiProperties;
import com.nexusai.platform.dto.AiSqlRequest;
import com.nexusai.platform.dto.AiSqlResponse;
import com.nexusai.platform.exception.ErrorCode;
import com.nexusai.platform.exception.SwBpmJsonApiException;
import com.nexusai.platform.exception.SwValidationException;
import com.nexusai.platform.prompt.PromptResourceService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;
import org.springframework.util.StopWatch;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
public class DefaultAiSqlService implements AiSqlService {

    private static final Set<String> BANNED_KEYWORDS = Set.of(
            "INSERT", "UPDATE", "DELETE", "DROP", "ALTER", "CREATE", "MERGE",
            "TRUNCATE", "GRANT", "REVOKE", "RENAME", "REPLACE", "UPSERT",
            "EXEC", "EXECUTE", "COPY", "LOAD DATA", "ATTACH", "DETACH",
            "INTO OUTFILE", "INTO DUMPFILE"
    );

    private static final Set<String> REQUIRED_KINDS = Set.of("SELECT", "WITH");

    private static final Set<String> DEFAULT_TABLES = Set.of(
            "CUSTOMERS", "ORDERS", "PRODUCTS", "INVOICES", "EMPLOYEES",
            "DEPARTMENTS", "SURVEYS", "ACTIVITIES"
    );

    private final ChatClient.Builder chatClientBuilder;
    private final PromptResourceService prompts;
    private final AiProperties aiProperties;
    private final AiSqlValidator validator;
    private final AiSqlExecutor executor;

    public DefaultAiSqlService(ChatClient.Builder chatClientBuilder,
                               PromptResourceService prompts,
                               AiProperties aiProperties,
                               AiSqlValidator validator,
                               AiSqlExecutor executor) {
        this.chatClientBuilder = chatClientBuilder;
        this.prompts = prompts;
        this.aiProperties = aiProperties;
        this.validator = validator;
        this.executor = executor;
    }

    @Override
    public Mono<AiSqlResponse> process(AiSqlRequest request) {
        return Mono.fromCallable(() -> {
            StopWatch total = new StopWatch();
            total.start();
            Set<String> allowList = resolveTables(request.tablesAllowList());
            int maxRows = request.maxRows() != null ? request.maxRows() : 100;

            String dialect = StringUtils.hasText(request.dialect()) ? request.dialect().trim() : "STANDARD";
            String tablesCsv = String.join(", ", allowList);

            String generationPrompt = prompts.resolve(PromptResourceService.SQL_GENERATION, Map.of(
                    "tables", tablesCsv,
                    "question", request.question()
            ));
            generationPrompt = generationPrompt + "\n\nDialect: " + dialect
                    + "\nMax rows: " + maxRows
                    + "\nReturn ONLY the SQL query without markdown fences or explanation.";

            String sql;
            try {
                sql = chatClientBuilder.build()
                        .prompt()
                        .system("You translate natural language into safe SELECT-only SQL. No INSERT/UPDATE/DELETE/DROP.")
                        .user(generationPrompt)
                        .call()
                        .content();
                sql = stripFences(sql);
            } catch (Exception e) {
                sql = fallbackSql(request.question(), allowList, maxRows);
                log.warn("SQL generation via model failed, using fallback. cause={}", e.getMessage());
            }

            AiSqlValidator.ValidationResult vr = validator.validate(sql, allowList, maxRows);
            if (!vr.valid()) {
                throw new SwValidationException("Generated SQL failed validation: " + String.join("; ", vr.warnings()));
            }

            boolean shouldExec = Boolean.TRUE.equals(request.execute());
            AiSqlExecutor.ExecResult exec = new AiSqlExecutor.ExecResult(false, 0L, 0, List.of(), List.of());
            if (shouldExec) {
                exec = executor.execute(vr.normalizedSql(), maxRows);
            }

            String answer;
            if (shouldExec) {
                answer = summarizeNaturalLanguage(request.question(), vr.normalizedSql(), exec.rows(), exec.columns());
            } else {
                answer = "SQL generated and validated successfully (execution was skipped because execute=false).";
            }

            total.stop();
            String model = StringUtils.hasText(request.model())
                    ? request.model()
                    : (aiProperties.chat() != null ? aiProperties.chat().model() : null);

            return new AiSqlResponse(
                    request.question(),
                    vr.normalizedSql(),
                    true,
                    vr.warnings().isEmpty() ? List.of() : vr.warnings(),
                    exec.executed(),
                    exec.rowsReturned(),
                    exec.latencyMs(),
                    exec.columns(),
                    exec.rows(),
                    answer,
                    total.getTotalTimeMillis(),
                    model
            );
        }).subscribeOn(Schedulers.boundedElastic())
                .onErrorMap(e -> !(e instanceof SwBpmJsonApiException),
                        e -> new SwBpmJsonApiException(ErrorCode.LLM_FAILURE, "AI SQL pipeline failed: " + e.getMessage(), e) {
                        });
    }

    private Set<String> resolveTables(List<String> tables) {
        Set<String> set = new LinkedHashSet<>();
        if (tables != null) {
            for (String t : tables) {
                if (StringUtils.hasText(t)) {
                    set.add(t.trim().toUpperCase(Locale.ROOT));
                }
            }
        }
        if (set.isEmpty()) {
            set.addAll(DEFAULT_TABLES);
        }
        return set;
    }

    private static String stripFences(String sql) {
        if (sql == null) return "";
        String s = sql.trim();
        if (s.startsWith("```")) {
            int end = s.indexOf("```", 3);
            if (end > 0) {
                s = s.substring(3, end).trim();
            } else {
                s = s.substring(3).trim();
            }
        }
        if (s.toLowerCase(Locale.ROOT).startsWith("sql\n")) {
            s = s.substring(4).trim();
        }
        return s;
    }

    private static String fallbackSql(String question, Set<String> tables, int maxRows) {
        String pick = tables.stream()
                .filter(t -> t.contains("CUSTOMER") || t.contains("ORDER") || t.contains("PRODUCT"))
                .findFirst()
                .orElseGet(() -> tables.iterator().next());
        return "SELECT * FROM " + pick + " LIMIT " + maxRows;
    }

    private String summarizeNaturalLanguage(String question,
                                            String sql,
                                            List<Map<String, Object>> rows,
                                            List<AiSqlResponse.ColumnMeta> columns) {
        StringBuilder sb = new StringBuilder();
        sb.append("For the question: ").append(question).append("\n");
        sb.append("Executed SQL: ").append(sql).append("\n");
        if (rows == null || rows.isEmpty()) {
            sb.append("No rows returned.");
            return sb.toString();
        }
        sb.append("Rows returned: ").append(rows.size()).append(".\n");
        List<String> names = columns != null ? columns.stream().map(AiSqlResponse.ColumnMeta::name).toList() : List.of();
        int preview = Math.min(5, rows.size());
        sb.append("Preview (first ").append(preview).append(" rows):\n");
        for (int i = 0; i < preview; i++) {
            Map<String, Object> r = rows.get(i);
            List<Object> vals;
            if (names.isEmpty()) {
                vals = new ArrayList<>(r.values());
            } else {
                vals = new ArrayList<>();
                for (String n : names) vals.add(r.get(n));
            }
            sb.append("  Row ").append(i + 1).append(": ").append(vals).append('\n');
        }
        return sb.toString().trim();
    }
}
