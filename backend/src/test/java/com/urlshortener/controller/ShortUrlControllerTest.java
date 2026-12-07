package com.urlshortener.controller;

import com.urlshortener.config.RateLimitProperties;
import com.urlshortener.dto.CreateShortUrlRequest;
import com.urlshortener.dto.DailyClicks;
import com.urlshortener.dto.MetricCount;
import com.urlshortener.dto.PagedResponse;
import com.urlshortener.dto.ShortUrlResponse;
import com.urlshortener.dto.ShortUrlSummaryResponse;
import com.urlshortener.dto.UrlStatsResponse;
import com.urlshortener.exception.AliasAlreadyExistsException;
import com.urlshortener.exception.LinkExpiredException;
import com.urlshortener.exception.UrlNotFoundException;
import com.urlshortener.service.RateLimitService;
import com.urlshortener.service.ShortUrlService;
import com.urlshortener.util.ClientIpResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ShortUrlController.class)
@Import({RateLimitProperties.class, ClientIpResolver.class})
class ShortUrlControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ShortUrlService shortUrlService;

    @MockitoBean
    private RateLimitService rateLimitService;

    @BeforeEach
    void allowRateLimitByDefault() {
        when(rateLimitService.checkLimit(anyString(), anyString(), anyLong()))
                .thenReturn(RateLimitService.RateLimitDecision.allowedDecision());
    }

    @Test
    void createsShortUrlSuccessfully() throws Exception {
        when(shortUrlService.createShortUrl(any(CreateShortUrlRequest.class)))
                .thenReturn(new ShortUrlResponse(
                        "spring25",
                        "http://localhost:8080/spring25",
                        "https://spring.io",
                        Instant.now(),
                        null
                ));

        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "originalUrl": "https://spring.io",
                                  "customAlias": "spring25"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.shortCode").value("spring25"))
                .andExpect(jsonPath("$.shortUrl").value("http://localhost:8080/spring25"));
    }

    @Test
    void returns400WithConsistentErrorFormatOnValidationFailure() throws Exception {
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "originalUrl": "ftp://invalid.com",
                                  "customAlias": "ab"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.path").value("/api/urls"));
    }

    @Test
    void returns409WhenAliasAlreadyExists() throws Exception {
        when(shortUrlService.createShortUrl(any(CreateShortUrlRequest.class)))
                .thenThrow(new AliasAlreadyExistsException("taken1"));

        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "originalUrl": "https://example.com",
                                  "customAlias": "taken1"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.path").value("/api/urls"));
    }

    @Test
    void redirectsWith302OnValidShortCode() throws Exception {
        when(shortUrlService.resolveForRedirect("abc1", "127.0.0.1", "JUnit", null))
                .thenReturn("https://example.com/target");

        mockMvc.perform(get("/abc1").header("User-Agent", "JUnit"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "https://example.com/target"));
    }

    @Test
    void returns404WhenShortCodeNotFound() throws Exception {
        when(shortUrlService.resolveForRedirect(anyString(), anyString(), any(), any()))
                .thenThrow(new UrlNotFoundException("missing1"));

        mockMvc.perform(get("/missing1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.path").value("/missing1"));
    }

    @Test
    void returns410WhenShortCodeExpired() throws Exception {
        when(shortUrlService.resolveForRedirect(anyString(), anyString(), any(), any()))
                .thenThrow(new LinkExpiredException("old1"));

        mockMvc.perform(get("/old1"))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.status").value(410))
                .andExpect(jsonPath("$.error").value("Gone"))
                .andExpect(jsonPath("$.path").value("/old1"));
    }

    @Test
    void returns429WithRetryAfterHeaderWhenRateLimited() throws Exception {
        when(rateLimitService.checkLimit(anyString(), anyString(), anyLong()))
                .thenReturn(new RateLimitService.RateLimitDecision(false, 42L));

        mockMvc.perform(get("/abc1"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "42"))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.path").value("/abc1"));
    }

    @Test
    void returns204OnDelete() throws Exception {
        mockMvc.perform(delete("/api/urls/abc1"))
                .andExpect(status().isNoContent());
    }

    @Test
    void returnsStatsResponse() throws Exception {
        when(shortUrlService.getStats("abc1", 7)).thenReturn(new UrlStatsResponse(
                "abc1",
                "https://spring.io",
                12L,
                List.of(new DailyClicks(LocalDate.of(2026, 12, 7), 12L)),
                List.of(new MetricCount("Direct", 12L)),
                List.of(new MetricCount("Chrome · Windows · Desktop", 12L)),
                List.of(new MetricCount("Localhost, Local Network", 12L))
        ));

        mockMvc.perform(get("/api/urls/abc1/stats").param("days", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shortCode").value("abc1"))
                .andExpect(jsonPath("$.totalClicks").value(12))
                .andExpect(jsonPath("$.clicksPerDay[0].clicks").value(12))
                .andExpect(jsonPath("$.topReferrers[0].value").value("Direct"))
                .andExpect(jsonPath("$.topLocations[0].value").value("Localhost, Local Network"));
    }

    @Test
    void returnsPaginatedShortUrls() throws Exception {
        when(shortUrlService.listShortUrls(any(Pageable.class))).thenReturn(new PagedResponse<>(
                List.of(new ShortUrlSummaryResponse(
                        "abc1",
                        "http://localhost:8080/abc1",
                        "https://spring.io",
                        Instant.now(),
                        null,
                        5L
                )),
                0, 20, 1L, 1, true
        ));

        mockMvc.perform(get("/api/urls"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].shortCode").value("abc1"))
                .andExpect(jsonPath("$.content[0].totalClicks").value(5))
                .andExpect(jsonPath("$.totalElements").value(1));
    }
}
