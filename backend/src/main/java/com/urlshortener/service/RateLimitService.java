package com.urlshortener.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;

@Slf4j
@Service
public class RateLimitService {

    private static final String KEY_PREFIX = "rate_limit:";
    private static final long WINDOW_SECONDS = 60L;

    private static final DefaultRedisScript<Long> FIXED_WINDOW_SCRIPT = new DefaultRedisScript<>(
            """
            local current = redis.call('INCR', KEYS[1])
            if current == 1 then
                redis.call('EXPIRE', KEYS[1], ARGV[1])
            end
            return current
            """,
            Long.class
    );

    private final StringRedisTemplate redisTemplate;
    private final Clock clock;

    @Autowired
    public RateLimitService(StringRedisTemplate redisTemplate) {
        this(redisTemplate, Clock.systemUTC());
    }

    RateLimitService(StringRedisTemplate redisTemplate, Clock clock) {
        this.redisTemplate = redisTemplate;
        this.clock = clock;
    }

    public RateLimitDecision checkLimit(String action, String clientIp, long maxRequestsPerMinute) {
        if (maxRequestsPerMinute <= 0) {
            return RateLimitDecision.allowedDecision();
        }

        long nowSeconds = clock.instant().getEpochSecond();
        long window = nowSeconds / WINDOW_SECONDS;
        long retryAfter = Math.max(1L, WINDOW_SECONDS - (nowSeconds % WINDOW_SECONDS));
        String key = KEY_PREFIX + action + ":" + clientIp + ":" + window;

        Long count = redisTemplate.execute(
                FIXED_WINDOW_SCRIPT,
                List.of(key),
                String.valueOf(WINDOW_SECONDS)
        );

        if (count != null && count > maxRequestsPerMinute) {
            log.debug("Rate limit exceeded for action={}, ip={}, count={}/{}",
                    action, clientIp, count, maxRequestsPerMinute);
            return new RateLimitDecision(false, retryAfter);
        }
        return RateLimitDecision.allowedDecision();
    }

    public record RateLimitDecision(boolean allowed, long retryAfterSeconds) {
        public static RateLimitDecision allowedDecision() {
            return new RateLimitDecision(true, 0L);
        }
    }
}
