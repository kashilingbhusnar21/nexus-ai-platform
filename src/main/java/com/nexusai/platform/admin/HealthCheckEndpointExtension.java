package com.nexusai.platform.admin;

import com.nexusai.platform.sql.DemoSqlDatabase;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

import java.sql.Connection;

/**
 * Contributes AI SQL demo database health to the Actuator {@code /actuator/health} endpoint.
 *
 * <p>The AI SQL showcase runs against a self-contained in-memory H2 database, so this indicator
 * verifies that the demo datasource is reachable and remains read-only. Component name
 * {@code aiSqlDemo} surfaces as {@code components.aiSqlDemo} in the health response.</p>
 */
@Component("aiSqlDemo")
public class HealthCheckEndpointExtension implements HealthIndicator {

    private static final int VALIDATION_TIMEOUT_SECONDS = 2;

    private final DemoSqlDatabase demoSqlDatabase;

    public HealthCheckEndpointExtension(DemoSqlDatabase demoSqlDatabase) {
        this.demoSqlDatabase = demoSqlDatabase;
    }

    @Override
    public Health health() {
        try (Connection connection = demoSqlDatabase.getReadOnlyConnection()) {
            if (connection.isValid(VALIDATION_TIMEOUT_SECONDS)) {
                return Health.up()
                        .withDetail("database", "h2-in-memory")
                        .withDetail("readOnly", connection.isReadOnly())
                        .build();
            }
            return Health.down()
                    .withDetail("database", "h2-in-memory")
                    .withDetail("reason", "connection validation failed")
                    .build();
        } catch (Exception e) {
            return Health.down(e)
                    .withDetail("database", "h2-in-memory")
                    .build();
        }
    }
}
