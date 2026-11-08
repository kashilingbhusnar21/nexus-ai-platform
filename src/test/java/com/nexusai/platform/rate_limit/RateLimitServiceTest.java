package com.nexusai.platform.rate_limit;

import com.nexusai.platform.config.RateLimitProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RateLimitServiceTest {

    private RateLimitProperties properties(int perMinute) {
        return new RateLimitProperties(
                new RateLimitProperties.Chat(perMinute),
                new RateLimitProperties.Rag(perMinute),
                new RateLimitProperties.Embeddings(perMinute),
                perMinute);
    }

    @Test
    @DisplayName("acquiring up to the limit succeeds and the next acquire is rejected")
    void exceedingLimitThrows() {
        RateLimitService service = new RateLimitService(properties(2));

        assertDoesNotThrow(() -> service.acquire(RateLimitService.Bucket.CHAT, "user-1"));
        assertDoesNotThrow(() -> service.acquire(RateLimitService.Bucket.CHAT, "user-1"));

        assertThrows(RateLimitService.RateLimitExceededException.class,
                () -> service.acquire(RateLimitService.Bucket.CHAT, "user-1"));
    }

    @Test
    @DisplayName("different identities have independent windows")
    void differentIdentitiesHaveIndependentWindows() {
        RateLimitService service = new RateLimitService(properties(1));

        assertDoesNotThrow(() -> service.acquire(RateLimitService.Bucket.CHAT, "user-a"));
        assertThrows(RateLimitService.RateLimitExceededException.class,
                () -> service.acquire(RateLimitService.Bucket.CHAT, "user-a"));
        assertDoesNotThrow(() -> service.acquire(RateLimitService.Bucket.CHAT, "user-b"));
    }

    @Test
    @DisplayName("different buckets have independent windows for the same identity")
    void differentBucketsHaveIndependentWindows() {
        RateLimitService service = new RateLimitService(properties(1));

        assertDoesNotThrow(() -> service.acquire(RateLimitService.Bucket.CHAT, "user-a"));
        assertThrows(RateLimitService.RateLimitExceededException.class,
                () -> service.acquire(RateLimitService.Bucket.CHAT, "user-a"));
        assertDoesNotThrow(() -> service.acquire(RateLimitService.Bucket.RAG, "user-a"));
    }
}
