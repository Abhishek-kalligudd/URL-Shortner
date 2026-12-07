package com.urlshortener.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.urlshortener.dto.CachedShortUrl;
import com.urlshortener.entity.ShortUrl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UrlCacheServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private ObjectMapper objectMapper;
    private UrlCacheService urlCacheService;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().findAndRegisterModules();
        urlCacheService = new UrlCacheService(redisTemplate, objectMapper);
        ReflectionTestUtils.setField(urlCacheService, "defaultTtlHours", 24L);
    }

    @Test
    void putsWithDefault24HourTtlWhenNoExpiry() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        ShortUrl shortUrl = ShortUrl.builder()
                .id(1L)
                .shortCode("1")
                .originalUrl("https://example.com")
                .build();

        urlCacheService.put(shortUrl);

        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOperations).set(eq("url:cache:1"), jsonCaptor.capture(), eq(Duration.ofHours(24)));
        assertThat(jsonCaptor.getValue()).contains("https://example.com");
    }

    @Test
    void putsWithRemainingExpiryTtlWhenExpiryPresent() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        Instant expiresAt = Instant.now().plus(2, ChronoUnit.HOURS);
        ShortUrl shortUrl = ShortUrl.builder()
                .id(2L)
                .shortCode("2")
                .originalUrl("https://example.com/expiring")
                .expiresAt(expiresAt)
                .build();

        urlCacheService.put(shortUrl);

        ArgumentCaptor<Duration> ttlCaptor = ArgumentCaptor.forClass(Duration.class);
        verify(valueOperations).set(eq("url:cache:2"), org.mockito.ArgumentMatchers.anyString(), ttlCaptor.capture());
        assertThat(ttlCaptor.getValue()).isBetween(Duration.ofMinutes(119), Duration.ofMinutes(120));
    }

    @Test
    void skipsCachingIfAlreadyExpired() {
        ShortUrl shortUrl = ShortUrl.builder()
                .id(3L)
                .shortCode("3")
                .originalUrl("https://example.com/old")
                .expiresAt(Instant.now().minus(5, ChronoUnit.MINUTES))
                .build();

        urlCacheService.put(shortUrl);

        verifyNoInteractions(redisTemplate);
    }

    @Test
    void returnsCachedEntryOnHitAndEvictsCorruptEntry() throws Exception {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        CachedShortUrl expected = new CachedShortUrl(5L, "https://example.com", null);
        when(valueOperations.get("url:cache:5")).thenReturn(objectMapper.writeValueAsString(expected));

        Optional<CachedShortUrl> result = urlCacheService.get("5");
        assertThat(result).contains(expected);

        when(valueOperations.get("url:cache:bad")).thenReturn("{not-json");
        assertThat(urlCacheService.get("bad")).isEmpty();
        verify(redisTemplate).delete("url:cache:bad");
    }
}
