package com.urlshortener.service;

import com.urlshortener.entity.ClickEvent;
import com.urlshortener.entity.ShortUrl;
import com.urlshortener.repository.ClickEventRepository;
import com.urlshortener.repository.ShortUrlRepository;
import com.urlshortener.util.UserAgentParser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
public class ClickTrackingService {

    public static final String CLICK_COUNTER_PREFIX = "url:clicks:";

    private final StringRedisTemplate redisTemplate;
    private final ClickEventRepository clickEventRepository;
    private final ShortUrlRepository shortUrlRepository;
    private final UserAgentParser userAgentParser;
    private final GeoIpService geoIpService;

    @Async("clickTrackingExecutor")
    public void recordClick(
            Long urlId,
            String shortCode,
            String ipAddress,
            String userAgent,
            String referrer,
            Instant clickedAt
    ) {
        try {
            redisTemplate.opsForValue().increment(counterKey(shortCode));
        } catch (Exception ex) {
            log.warn("Failed to increment Redis click counter for shortCode={}", shortCode, ex);
        }

        try {
            UserAgentParser.ParsedUserAgent parsedUa = userAgentParser.parse(userAgent);
            GeoIpService.GeoLocation geo = geoIpService.resolve(ipAddress);

            ShortUrl urlRef = shortUrlRepository.getReferenceById(urlId);
            ClickEvent event = ClickEvent.builder()
                    .shortUrl(urlRef)
                    .clickedAt(clickedAt != null ? clickedAt : Instant.now())
                    .ipAddress(truncate(ipAddress, 45))
                    .userAgent(truncate(userAgent, 512))
                    .referrer(truncate(referrer, 2048))
                    .browser(truncate(parsedUa.browser(), 64))
                    .os(truncate(parsedUa.os(), 64))
                    .deviceType(truncate(parsedUa.deviceType(), 32))
                    .country(truncate(geo.country(), 100))
                    .city(truncate(geo.city(), 100))
                    .build();
            clickEventRepository.save(event);
        } catch (Exception ex) {
            log.warn("Failed to persist click event for shortCode={}", shortCode, ex);
        }
    }

    public long getPendingClicks(String shortCode) {
        String value = redisTemplate.opsForValue().get(counterKey(shortCode));
        if (value == null) {
            return 0L;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    public void deleteCounter(String shortCode) {
        redisTemplate.delete(counterKey(shortCode));
    }

    public static String counterKey(String shortCode) {
        return CLICK_COUNTER_PREFIX + shortCode;
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
