package com.urlshortener.scheduler;

import com.urlshortener.repository.ShortUrlRepository;
import com.urlshortener.service.ClickTrackingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
public class ClickFlushScheduler {

    private final StringRedisTemplate redisTemplate;
    private final ShortUrlRepository shortUrlRepository;

    @Scheduled(fixedDelayString = "${app.scheduler.flush-interval-ms:30000}")
    @Transactional
    public void flushClickCounters() {
        Set<String> keys = scanCounterKeys();
        if (keys.isEmpty()) {
            return;
        }

        for (String key : keys) {
            String rawCount = redisTemplate.opsForValue().getAndDelete(key);
            if (rawCount == null) {
                continue;
            }
            long delta;
            try {
                delta = Long.parseLong(rawCount);
            } catch (NumberFormatException ex) {
                log.warn("Invalid click counter value '{}' for key={}", rawCount, key);
                continue;
            }
            if (delta <= 0) {
                continue;
            }

            String shortCode = key.substring(ClickTrackingService.CLICK_COUNTER_PREFIX.length());
            try {
                int updated = shortUrlRepository.incrementTotalClicks(shortCode, delta);
                if (updated == 0) {
                    log.debug("Skipped click flush for deleted or missing shortCode={}", shortCode);
                }
            } catch (Exception ex) {
                log.error("Failed to flush {} clicks for shortCode={}, restoring Redis counter", delta, shortCode, ex);
                redisTemplate.opsForValue().increment(key, delta);
            }
        }
    }

    private Set<String> scanCounterKeys() {
        Set<String> keys = new HashSet<>();
        ScanOptions options = ScanOptions.scanOptions()
                .match(ClickTrackingService.CLICK_COUNTER_PREFIX + "*")
                .count(500)
                .build();
        try (Cursor<String> cursor = redisTemplate.scan(options)) {
            while (cursor.hasNext()) {
                keys.add(cursor.next());
            }
        }
        return keys;
    }
}
