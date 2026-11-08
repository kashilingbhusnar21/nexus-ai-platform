package com.nexusai.platform.rate_limit;

import com.nexusai.platform.config.RateLimitProperties;
import com.nexusai.platform.exception.ErrorCode;
import com.nexusai.platform.exception.SwBpmJsonApiException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Slf4j
@Component
public class RateLimitService {

    public enum Bucket {
        CHAT, RAG, EMBEDDINGS, MULTIMODAL, SQL, TOOLS, MCP
    }

    private final RateLimitProperties properties;
    private final Map<String, WindowState> windows = new ConcurrentHashMap<>();

    public RateLimitService(RateLimitProperties properties) {
        this.properties = properties;
    }

    public void acquire(Bucket bucket, String identity) {
        int limit = resolveLimit(bucket);
        limit = limit > 0 ? limit : Integer.MAX_VALUE;
        String key = bucket.name() + "|" + (StringUtils.hasText(identity) ? identity : "anon");
        WindowState state = windows.computeIfAbsent(key, k -> new WindowState());
        synchronized (state) {
            long now = Instant.now().getEpochSecond();
            state.evict(now);
            int current = state.count();
            if (current >= limit) {
                log.warn("Rate limit exceeded for bucket={} identity={} current={} limit={}", bucket, identity, current, limit);
                throw new RateLimitExceededException(bucket, limit, state.windowStartEpoch(), now);
            }
            state.add(now);
        }
    }

    private int resolveLimit(Bucket bucket) {
        return switch (bucket) {
            case CHAT -> properties.chat() != null && properties.chat().requestsPerMinute() != null
                    ? properties.chat().requestsPerMinute() : defaults();
            case RAG -> properties.rag() != null && properties.rag().requestsPerMinute() != null
                    ? properties.rag().requestsPerMinute() : defaults();
            case EMBEDDINGS -> properties.embeddings() != null && properties.embeddings().requestsPerMinute() != null
                    ? properties.embeddings().requestsPerMinute() : defaults();
            default -> defaults();
        };
    }

    private int defaults() {
        return properties.defaultsRequestsPerMinute() != null ? properties.defaultsRequestsPerMinute() : 120;
    }

    private static class WindowState {
        private final LinkedHashMap<Long, AtomicInteger> minuteCounts = new LinkedHashMap<>();
        private long startEpoch = Instant.now().getEpochSecond();

        synchronized long windowStartEpoch() { return startEpoch; }

        synchronized int count() {
            return minuteCounts.values().stream().mapToInt(AtomicInteger::get).sum();
        }

        synchronized void add(long epochSecond) {
            long minute = epochSecond / 60;
            minuteCounts.computeIfAbsent(minute, k -> new AtomicInteger()).incrementAndGet();
        }

        synchronized void evict(long now) {
            long currentMinute = now / 60;
            if (minuteCounts.isEmpty()) {
                startEpoch = now;
                return;
            }
            Iterator<Map.Entry<Long, AtomicInteger>> it = minuteCounts.entrySet().iterator();
            long threshold = currentMinute - 1;
            boolean modified = false;
            while (it.hasNext()) {
                Map.Entry<Long, AtomicInteger> e = it.next();
                if (e.getKey() < threshold) {
                    it.remove();
                    modified = true;
                }
            }
            if (modified || minuteCounts.isEmpty()) {
                startEpoch = now;
            }
        }
    }

    public static class RateLimitExceededException extends SwBpmJsonApiException {
        public RateLimitExceededException(Bucket bucket, int limit, long windowStart, long now) {
            super(ErrorCode.RATE_LIMITED,
                    "Rate limit exceeded for " + bucket + " (" + limit + " requests/minute). Window start=" + windowStart + " now=" + now);
        }
    }
}
