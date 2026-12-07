package com.urlshortener.service;

import com.urlshortener.entity.ClickEvent;
import com.urlshortener.entity.ShortUrl;
import com.urlshortener.repository.ClickEventRepository;
import com.urlshortener.repository.ShortUrlRepository;
import com.urlshortener.util.UserAgentParser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ClickTrackingServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Mock
    private ClickEventRepository clickEventRepository;

    @Mock
    private ShortUrlRepository shortUrlRepository;

    @Mock
    private GeoIpService geoIpService;

    private ClickTrackingService clickTrackingService;

    @BeforeEach
    void setUp() {
        clickTrackingService = new ClickTrackingService(
                redisTemplate,
                clickEventRepository,
                shortUrlRepository,
                new UserAgentParser(),
                geoIpService
        );
    }

    @Test
    void incrementsRedisCounterAndPersistsEnrichedClickEvent() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        ShortUrl ref = ShortUrl.builder().id(7L).shortCode("c1").build();
        when(shortUrlRepository.getReferenceById(7L)).thenReturn(ref);
        when(geoIpService.resolve("203.0.113.5")).thenReturn(new GeoIpService.GeoLocation("India", "Bengaluru"));

        Instant now = Instant.now();
        String chromeUa = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/138.0.0.0 Safari/537.36";
        clickTrackingService.recordClick(7L, "c1", "203.0.113.5", chromeUa, "https://google.com", now);

        verify(valueOperations).increment("url:clicks:c1");
        ArgumentCaptor<ClickEvent> captor = ArgumentCaptor.forClass(ClickEvent.class);
        verify(clickEventRepository).save(captor.capture());
        assertThat(captor.getValue().getBrowser()).isEqualTo("Chrome");
        assertThat(captor.getValue().getOs()).isEqualTo("Windows");
        assertThat(captor.getValue().getDeviceType()).isEqualTo("Desktop");
        assertThat(captor.getValue().getCountry()).isEqualTo("India");
        assertThat(captor.getValue().getCity()).isEqualTo("Bengaluru");
    }

    @Test
    void parsesPendingClicksSafely() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("url:clicks:c2")).thenReturn("12");
        when(valueOperations.get("url:clicks:bad")).thenReturn("nan");

        assertThat(clickTrackingService.getPendingClicks("c2")).isEqualTo(12L);
        assertThat(clickTrackingService.getPendingClicks("bad")).isEqualTo(0L);
    }
}
