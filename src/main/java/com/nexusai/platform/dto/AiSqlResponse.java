package com.nexusai.platform.dto;

import java.util.List;
import java.util.Map;

public record AiSqlResponse(
        String question,
        String generatedSql,
        Boolean validated,
        List<String> validationWarnings,
        Boolean executed,
        Integer rowsReturned,
        Long executionLatencyMs,
        List<ColumnMeta> columns,
        List<Map<String, Object>> rows,
        String naturalLanguageAnswer,
        Long totalLatencyMs,
        String model
) {
    public record ColumnMeta(
            String name,
            String type,
            Integer nullable
    ) {
    }
}
