package com.nexusai.platform.config;

import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.scheduler.Schedulers;

import java.util.HashMap;
import java.util.Map;

@Configuration
public class TracingConfig {

    @Bean
    public String wrappingSchedulerHook() {
        final String hookKey = "mdc-trace-propagation";

        Schedulers.onScheduleHook(hookKey, runnable -> {
            final Map<String, String> snapshot = MDC.getCopyOfContextMap();
            return () -> {
                Map<String, String> previous = MDC.getCopyOfContextMap();
                if (snapshot != null) {
                    MDC.setContextMap(snapshot);
                }
                try {
                    runnable.run();
                } finally {
                    if (previous != null) {
                        MDC.setContextMap(previous);
                    } else {
                        MDC.clear();
                    }
                }
            };
        });

        try {
            Class<?> cs = Class.forName("reactor.core.scheduler.ContextSnapshot");
            java.lang.reflect.Method set = cs.getMethod("setThreadLocalAccessor",
                    String.class, java.util.function.BiFunction.class, java.util.function.BiFunction.class);
            set.invoke(null, "slf4j-mdc",
                    (java.util.function.BiFunction<Object, Object, Map<String, String>>) (ctx, key) -> {
                        Map<String, String> copy = MDC.getCopyOfContextMap();
                        return copy != null ? copy : new HashMap<>();
                    },
                    (java.util.function.BiFunction<Object, Map<String, String>, Object>) (ctx, snapshot) -> {
                        if (snapshot != null && !snapshot.isEmpty()) {
                            MDC.setContextMap(snapshot);
                        }
                        return ctx;
                    });
        } catch (Exception ignored) {
            // ContextSnapshot.setThreadLocalAccessor not available in this reactor version;
            // the onScheduleHook above handles cross-thread MDC propagation instead.
        }

        return hookKey;
    }
}
