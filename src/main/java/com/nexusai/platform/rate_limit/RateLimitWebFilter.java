package com.nexusai.platform.rate_limit;

import com.nexusai.platform.observability.ObservationConstants;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.Map;

@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RateLimitWebFilter implements WebFilter {

    private static final Map<String, RateLimitService.Bucket> PATH_BUCKETS = Map.ofEntries(
            Map.entry("/api/v1/chat", RateLimitService.Bucket.CHAT),
            Map.entry("/api/v1/chat/stream", RateLimitService.Bucket.CHAT),
            Map.entry("/api/v1/chat/conversation", RateLimitService.Bucket.CHAT),
            Map.entry("/api/v1/rag", RateLimitService.Bucket.RAG),
            Map.entry("/api/v1/embeddings", RateLimitService.Bucket.EMBEDDINGS),
            Map.entry("/api/v1/ai/image-analyze", RateLimitService.Bucket.MULTIMODAL),
            Map.entry("/api/v1/ai/sql", RateLimitService.Bucket.SQL),
            Map.entry("/api/v1/ai", RateLimitService.Bucket.TOOLS),
            Map.entry("/api/v1/tools", RateLimitService.Bucket.TOOLS),
            Map.entry("/api/v1/mcp", RateLimitService.Bucket.MCP)
    );

    private final RateLimitService rateLimitService;
    private final MeterRegistry registry;

    public RateLimitWebFilter(RateLimitService rateLimitService, MeterRegistry registry) {
        this.rateLimitService = rateLimitService;
        this.registry = registry;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String path = exchange.getRequest().getPath().value();
        RateLimitService.Bucket bucket = matchBucket(path);
        if (bucket == null) {
            return chain.filter(exchange);
        }
        String identity = identityFrom(exchange);
        try {
            rateLimitService.acquire(bucket, identity);
            registry.counter(ObservationConstants.RATE_LIMIT_TOTAL, "bucket", bucket.name()).increment();
        } catch (RateLimitService.RateLimitExceededException rle) {
            log.warn("RATE_LIMIT path={} bucket={} identity={}", path, bucket, identity);
            registry.counter(ObservationConstants.RATE_LIMIT_EXCEEDED, "bucket", bucket.name()).increment();
            exchange.getResponse().setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
            exchange.getResponse().getHeaders().add("Retry-After", "60");
            return exchange.getResponse().setComplete();
        }
        return chain.filter(exchange);
    }

    private RateLimitService.Bucket matchBucket(String path) {
        if (path == null) return null;
        String p = path.endsWith("/") && path.length() > 1 ? path.substring(0, path.length() - 1) : path;
        String bestKey = null;
        RateLimitService.Bucket best = null;
        for (Map.Entry<String, RateLimitService.Bucket> e : PATH_BUCKETS.entrySet()) {
            String key = e.getKey();
            if ((p.equals(key) || p.startsWith(key + "/"))
                    && (bestKey == null || key.length() > bestKey.length())) {
                bestKey = key;
                best = e.getValue();
            }
        }
        return best;
    }

    private String identityFrom(ServerWebExchange exchange) {
        String auth = exchange.getRequest().getHeaders().getFirst("Authorization");
        if (auth != null && !auth.isBlank()) {
            int hash = auth.hashCode();
            return "u-" + (hash & 0x7fffffff);
        }
        String forwarded = exchange.getRequest().getHeaders().getFirst("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        if (exchange.getRequest().getRemoteAddress() != null) {
            return exchange.getRequest().getRemoteAddress().getAddress().getHostAddress();
        }
        return "anon";
    }
}
