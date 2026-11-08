package com.nexusai.platform.sql;

import com.nexusai.platform.exception.SwValidationException;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

@Component
public class AiSqlValidator {

    private static final Pattern LITERAL_REMOVE = Pattern.compile("'[^']*'|\"[^\"]*\"|`[^`]*`");

    private static final Set<String> READONLY_KINDS = Set.of(
            "SELECT", "WITH", "EXPLAIN", "DESCRIBE", "DESC", "SHOW"
    );

    private static final Set<String> BANNED_OPERATIONS = Set.of(
            "INSERT", "UPDATE", "DELETE", "DROP", "ALTER", "CREATE", "MERGE",
            "TRUNCATE", "GRANT", "REVOKE", "RENAME", "REPLACE", "UPSERT",
            "EXEC", "EXECUTE", "COPY", "LOAD", "ATTACH", "DETACH",
            "OUTFILE", "DUMPFILE"
    );

    private static final Pattern LIMIT_PATTERN = Pattern.compile(
            "\\bLIMIT\\s+(\\d+)(?:\\s*,\\s*(\\d+))?\\b",
            Pattern.CASE_INSENSITIVE
    );

    private static final int MAX_SQL_LENGTH = 10_000;

    public ValidationResult validate(String sql, Set<String> tablesAllowList, int maxRows) {
        List<String> warnings = new ArrayList<>();
        if (!StringUtils.hasText(sql)) {
            warnings.add("SQL is empty");
            return new ValidationResult(false, sql, warnings);
        }
        String raw = sql.trim();
        if (raw.length() > MAX_SQL_LENGTH) {
            warnings.add("SQL exceeds max allowed length (" + MAX_SQL_LENGTH + ")");
            return new ValidationResult(false, raw, warnings);
        }
        // detect semicolon injection (multiple statements)
        String stripped = stripLiterals(raw);
        int semicolons = countSemicolonsOutsideParens(stripped);
        if (semicolons > 0) {
            warnings.add("Multiple statements or trailing ';' are not allowed");
            return new ValidationResult(false, raw, warnings);
        }

        Set<String> tokens = tokenizeUpper(stripped);
        boolean anyReadonly = false;
        for (String kind : READONLY_KINDS) {
            if (tokens.contains(kind)) { anyReadonly = true; break; }
        }
        if (!anyReadonly) {
            warnings.add("SQL must start with SELECT, WITH, EXPLAIN, DESCRIBE, DESC, or SHOW");
        }
        for (String op : BANNED_OPERATIONS) {
            if (tokens.contains(op)) {
                warnings.add("Banned SQL keyword found: " + op);
            }
        }
        if (stripped.contains("--") || stripped.contains("/*") || stripped.contains("*/")) {
            warnings.add("SQL comments are not allowed");
        }
        if (stripped.toLowerCase(Locale.ROOT).contains("pg_sleep") ||
                stripped.toLowerCase(Locale.ROOT).contains("sleep(") ||
                stripped.toLowerCase(Locale.ROOT).contains("benchmark(") ||
                stripped.toLowerCase(Locale.ROOT).contains("waitfor delay")) {
            warnings.add("Sleep/delay functions are prohibited");
        }
        // table allowlist enforcement: crude scanner for FROM/JOIN identifiers
        Set<String> referencedTables = extractReferencedTables(stripped);
        if (!referencedTables.isEmpty()) {
            Set<String> allowUpper = new HashSet<>();
            for (String t : tablesAllowList) allowUpper.add(t.toUpperCase(Locale.ROOT));
            for (String t : referencedTables) {
                if (!allowUpper.contains(t.toUpperCase(Locale.ROOT))) {
                    warnings.add("Table '" + t + "' is not in the allowlist");
                }
            }
        }
        // LIMIT
        java.util.regex.Matcher limit = LIMIT_PATTERN.matcher(stripped);
        int effectiveLimit = -1;
        if (limit.find()) {
            if (limit.group(2) != null) {
                effectiveLimit = Integer.parseInt(limit.group(2));
            } else {
                effectiveLimit = Integer.parseInt(limit.group(1));
            }
        }
        if (effectiveLimit < 0) {
            String normalized = raw.stripTrailing().replaceFirst(";$", "").trim() + " LIMIT " + maxRows;
            return new ValidationResult(warnings.isEmpty(), normalized, warnings);
        }
        if (effectiveLimit > maxRows) {
            warnings.add("SQL LIMIT exceeds maxRows (" + maxRows + "); capping applied");
            String normalized = capLimit(stripped, raw, maxRows);
            return new ValidationResult(warnings.isEmpty(), normalized, warnings);
        }
        boolean valid = warnings.isEmpty();
        return new ValidationResult(valid, raw, warnings);
    }

    private String capLimit(String stripped, String raw, int maxRows) {
        java.util.regex.Matcher m = LIMIT_PATTERN.matcher(stripped);
        if (!m.find()) return raw + " LIMIT " + maxRows;
        String firstHalf = raw.substring(0, m.start());
        String tail;
        if (m.group(2) != null) {
            tail = " LIMIT " + m.group(1) + ", " + maxRows + raw.substring(m.end());
        } else {
            tail = " LIMIT " + maxRows + raw.substring(m.end());
        }
        return (firstHalf + tail).trim();
    }

    private Set<String> tokenizeUpper(String sql) {
        Set<String> out = new HashSet<>();
        String[] parts = sql.split("[^A-Za-z0-9_]+");
        for (String p : parts) {
            if (p != null && !p.isEmpty()) {
                out.add(p.toUpperCase(Locale.ROOT));
            }
        }
        return out;
    }

    private String stripLiterals(String sql) {
        return LITERAL_REMOVE.matcher(sql).replaceAll(" ");
    }

    private int countSemicolonsOutsideParens(String stripped) {
        int depth = 0;
        int count = 0;
        for (int i = 0; i < stripped.length(); i++) {
            char c = stripped.charAt(i);
            if (c == '(') depth++;
            else if (c == ')') depth = Math.max(0, depth - 1);
            else if (c == ';' && depth == 0) count++;
        }
        return count;
    }

    private Set<String> extractReferencedTables(String stripped) {
        Set<String> out = new HashSet<>();
        String upper = stripped.toUpperCase(Locale.ROOT);
        java.util.regex.Matcher fm = Pattern.compile(
                "\\b(FROM|JOIN|UPDATE|INTO|TABLE)\\s+([A-Za-z_][A-Za-z0-9_]*)", Pattern.CASE_INSENSITIVE
        ).matcher(stripped);
        while (fm.find()) {
            String kind = fm.group(1).toUpperCase(Locale.ROOT);
            if ("UPDATE".equals(kind) || "INTO".equals(kind)) {
                continue;
            }
            out.add(fm.group(2));
        }
        return out;
    }

    public record ValidationResult(boolean valid, String normalizedSql, List<String> warnings) {
    }
}
