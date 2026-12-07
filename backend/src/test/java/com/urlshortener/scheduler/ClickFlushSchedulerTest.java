package com.urlshortener.scheduler;

import com.urlshortener.repository.ShortUrlRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ClickFlushSchedulerTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Mock
    private ShortUrlRepository shortUrlRepository;

    private ClickFlushScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new ClickFlushScheduler(redisTemplate, shortUrlRepository);
    }

    @Test
    @SuppressWarnings("unchecked")
    void flushesPendingCountersIntoMySql() {
        Cursor<String> cursor = mock(Cursor.class);
        when(cursor.hasNext()).thenReturn(true, false);
        when(cursor.next()).thenReturn("url:clicks:abc1");
        when(redisTemplate.scan(any(ScanOptions.class))).thenReturn(cursor);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.getAndDelete("url:clicks:abc1")).thenReturn("7");
        when(shortUrlRepository.incrementTotalClicks("abc1", 7L)).thenReturn(1);

        scheduler.flushClickCounters();

        verify(shortUrlRepository).incrementTotalClicks("abc1", 7L);
    }

    @Test
    @SuppressWarnings("unchecked")
    void restoresCounterIfDatabaseUpdateFails() {
        Cursor<String> cursor = mock(Cursor.class);
        when(cursor.hasNext()).thenReturn(true, false);
        when(cursor.next()).thenReturn("url:clicks:abc2");
        when(redisTemplate.scan(any(ScanOptions.class))).thenReturn(cursor);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.getAndDelete("url:clicks:abc2")).thenReturn("5");
        when(shortUrlRepository.incrementTotalClicks("abc2", 5L)).thenThrow(new RuntimeException("DB down"));

        scheduler.flushClickCounters();

        verify(valueOperations).increment("url:clicks:abc2", 5L);
    }
}
