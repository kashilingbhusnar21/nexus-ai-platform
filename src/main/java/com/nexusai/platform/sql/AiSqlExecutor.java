package com.nexusai.platform.sql;

import com.nexusai.platform.dto.AiSqlResponse;
import com.nexusai.platform.exception.SwExternalServiceException;
import org.springframework.stereotype.Component;
import org.springframework.util.StopWatch;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Executes validated, read-only SQL against the in-memory AI SQL demo database.
 *
 * <p>Defence in depth: the connection is marked read-only, the statement carries a hard query
 * timeout, and the result set is bounded by {@code maxRows}. The caller is expected to have
 * already validated the SQL via {@link AiSqlValidator}.</p>
 */
@Component
public class AiSqlExecutor {

    private static final int QUERY_TIMEOUT_SECONDS = 5;

    private final DemoSqlDatabase demoSqlDatabase;

    public AiSqlExecutor(DemoSqlDatabase demoSqlDatabase) {
        this.demoSqlDatabase = demoSqlDatabase;
    }

    public ExecResult execute(String sql, int maxRows) {
        StopWatch sw = new StopWatch();
        sw.start();
        int rowLimit = maxRows > 0 ? maxRows : 100;

        try (Connection connection = demoSqlDatabase.getReadOnlyConnection();
             Statement statement = connection.createStatement()) {
            statement.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
            statement.setMaxRows(rowLimit);
            try (ResultSet resultSet = statement.executeQuery(sql)) {
                ResultSetMetaData meta = resultSet.getMetaData();
                List<AiSqlResponse.ColumnMeta> columns = extractColumns(meta);
                List<Map<String, Object>> rows = extractRows(resultSet, meta, rowLimit);
                sw.stop();
                return new ExecResult(true, sw.getTotalTimeMillis(), rows.size(), columns, rows);
            }
        } catch (SQLException e) {
            throw new SwExternalServiceException("AI SQL execution failed: " + e.getMessage(), e);
        }
    }

    private List<AiSqlResponse.ColumnMeta> extractColumns(ResultSetMetaData meta) throws SQLException {
        int count = meta.getColumnCount();
        List<AiSqlResponse.ColumnMeta> columns = new ArrayList<>(count);
        for (int i = 1; i <= count; i++) {
            columns.add(new AiSqlResponse.ColumnMeta(
                    meta.getColumnLabel(i),
                    meta.getColumnTypeName(i),
                    meta.isNullable(i) == ResultSetMetaData.columnNullable ? 1 : 0
            ));
        }
        return columns;
    }

    private List<Map<String, Object>> extractRows(ResultSet resultSet,
                                                  ResultSetMetaData meta,
                                                  int rowLimit) throws SQLException {
        int count = meta.getColumnCount();
        List<Map<String, Object>> rows = new ArrayList<>();
        while (resultSet.next() && rows.size() < rowLimit) {
            Map<String, Object> row = new LinkedHashMap<>();
            for (int i = 1; i <= count; i++) {
                row.put(meta.getColumnLabel(i), normalizeValue(resultSet.getObject(i)));
            }
            rows.add(row);
        }
        return rows;
    }

    private Object normalizeValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Timestamp ts) {
            return ts.toLocalDateTime().toString();
        }
        if (value instanceof java.sql.Date date) {
            return date.toLocalDate().toString();
        }
        if (value instanceof Time time) {
            return time.toLocalTime().toString();
        }
        if (value instanceof LocalDate || value instanceof LocalDateTime || value instanceof LocalTime) {
            return value.toString();
        }
        if (value instanceof BigDecimal bd) {
            return bd.stripTrailingZeros().toPlainString();
        }
        return value;
    }

    public record ExecResult(
            boolean executed,
            Long latencyMs,
            Integer rowsReturned,
            List<AiSqlResponse.ColumnMeta> columns,
            List<Map<String, Object>> rows
    ) {
    }
}
