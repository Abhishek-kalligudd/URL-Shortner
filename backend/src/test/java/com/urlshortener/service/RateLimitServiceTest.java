package com.urlshortener.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RateLimitServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    private RateLimitService rateLimitService;

    @BeforeEach
    void setUp() {
        // 120s + 15s -> window = 2, remaining in window = 45s
        Clock fixedClock = Clock.fixed(Instant.ofEpochSecond(135), ZoneOffset.UTC);
        rateLimitService = new RateLimitService(redisTemplate, fixedClock);
    }

    @Test
    void allowsRequestsWithinLimit() {
        when(redisTemplate.execute(any(RedisScript.class), eq(List.of("rate_limit:create:1.2.3.4:2")), eq("60")))
                .thenReturn(10L);

        RateLimitService.RateLimitDecision decision = rateLimitService.checkLimit("create", "1.2.3.4", 10L);

        assertThat(decision.allowed()).isTrue();
    }

    @Test
    void blocksRequestsAboveLimitWithRetryAfterSeconds() {
        when(redisTemplate.execute(any(RedisScript.class), eq(List.of("rate_limit:create:1.2.3.4:2")), eq("60")))
                .thenReturn(11L);

        RateLimitService.RateLimitDecision decision = rateLimitService.checkLimit("create", "1.2.3.4", 10L);

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.retryAfterSeconds()).isEqualTo(45L);
    }
}
