package com.nexusai.platform.observability;

import io.micrometer.core.instrument.config.MeterFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Observability wiring for AI metrics.
 *
 * <p>Note: this configuration deliberately does not inject {@link io.micrometer.core.instrument.MeterRegistry}.
 * A {@code @Configuration} class that both injects the registry and contributes a {@code MeterFilter} bean
 * creates a bean cycle (registry creation -> filter beans -> configuration instance -> registry). Common tags
 * are therefore configured declaratively via {@code management.metrics.tags.*} in the profile YAML.
 */
@Configuration
public class ObservationConfig {

    @Bean
    public MeterFilter aiMetricsFilter() {
        return MeterFilter.accept(
                (id) -> {
                    String name = id != null ? id.getName() : null;
                    if (name == null) {
                        return false;
                    }
                    return name.startsWith("ai.")
                            || name.startsWith("mcp.")
                            || name.startsWith("rag.")
                            || name.startsWith("rate_limit.");
                }
        );
    }
}
