package com.nexusai.platform.sql;

import com.nexusai.platform.exception.SwExternalServiceException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * Owns the self-contained, in-memory H2 database used by the AI SQL showcase module.
 *
 * <p>The database is deliberately isolated from the application's primary datasource so the
 * demonstration never runs generated SQL against a real system. It is seeded from
 * {@code sql/ai-sql-demo.sql} the first time it is accessed, and only read-only SELECT
 * statements are ever executed against it (see {@link AiSqlExecutor}).</p>
 */
@Slf4j
@Component
public class DemoSqlDatabase {

    private static final String DEMO_JDBC_URL =
            "jdbc:h2:mem:aisqldemo;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE";
    private static final String DEMO_USER = "sa";
    private static final String DEMO_PASSWORD = "";
    private static final String SCHEMA_SCRIPT = "sql/ai-sql-demo.sql";

    private final DataSource dataSource;
    private volatile boolean initialized;

    public DemoSqlDatabase() {
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName("org.h2.Driver");
        ds.setUrl(DEMO_JDBC_URL);
        ds.setUsername(DEMO_USER);
        ds.setPassword(DEMO_PASSWORD);
        this.dataSource = ds;
    }

    /**
     * @return a read-only connection to the demo database, initializing the schema on first use.
     */
    public Connection getReadOnlyConnection() throws SQLException {
        ensureInitialized();
        Connection connection = dataSource.getConnection();
        connection.setReadOnly(true);
        connection.setAutoCommit(false);
        return connection;
    }

    private void ensureInitialized() {
        if (initialized) {
            return;
        }
        synchronized (this) {
            if (initialized) {
                return;
            }
            try (Connection connection = dataSource.getConnection()) {
                ScriptUtils.executeSqlScript(connection, new ClassPathResource(SCHEMA_SCRIPT));
                initialized = true;
                log.info("AI SQL demo database initialized from {}", SCHEMA_SCRIPT);
            } catch (Exception e) {
                throw new SwExternalServiceException("Failed to initialize AI SQL demo database", e);
            }
        }
    }
}
