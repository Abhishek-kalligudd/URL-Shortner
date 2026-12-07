package com.urlshortener.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.urlshortener.dto.CachedShortUrl;
import com.urlshortener.entity.ShortUrl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class UrlCacheService {

    private static final String CACHE_KEY_PREFIX = "url:cache:";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    @Value("${app.cache.default-ttl-hours:24}")
    private long defaultTtlHours;

    public Optional<CachedShortUrl> get(String shortCode) {
        String key = cacheKey(shortCode);
        String raw = redisTemplate.opsForValue().get(key);
        if (raw == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(raw, CachedShortUrl.class));
        } catch (JsonProcessingException ex) {
            log.warn("Failed to deserialize cached URL for shortCode={}, evicting entry", shortCode, ex);
            redisTemplate.delete(key);
            return Optional.empty();
        }
    }

    public void put(ShortUrl shortUrl) {
        Instant now = Instant.now();
        Duration ttl;
        if (shortUrl.getExpiresAt() != null) {
            ttl = Duration.between(now, shortUrl.getExpiresAt());
            if (ttl.isZero() || ttl.isNegative()) {
                return;
            }
        } else {
            ttl = Duration.ofHours(defaultTtlHours);
        }

        CachedShortUrl cached = new CachedShortUrl(
                shortUrl.getId(),
                shortUrl.getOriginalUrl(),
                shortUrl.getExpiresAt()
        );
        try {
            String json = objectMapper.writeValueAsString(cached);
            redisTemplate.opsForValue().set(cacheKey(shortUrl.getShortCode()), json, ttl);
        } catch (JsonProcessingException ex) {
            log.warn("Failed to serialize URL for caching shortCode={}", shortUrl.getShortCode(), ex);
        }
    }

    public void evict(String shortCode) {
        redisTemplate.delete(cacheKey(shortCode));
    }

    public static String cacheKey(String shortCode) {
        return CACHE_KEY_PREFIX + shortCode;
    }
}
