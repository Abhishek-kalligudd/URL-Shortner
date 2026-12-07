package com.urlshortener.service;

import com.urlshortener.dto.CachedShortUrl;
import com.urlshortener.dto.CreateShortUrlRequest;
import com.urlshortener.dto.PagedResponse;
import com.urlshortener.dto.ShortUrlResponse;
import com.urlshortener.dto.ShortUrlSummaryResponse;
import com.urlshortener.dto.UrlStatsResponse;
import com.urlshortener.entity.ShortUrl;
import com.urlshortener.exception.AliasAlreadyExistsException;
import com.urlshortener.exception.InvalidUrlException;
import com.urlshortener.exception.LinkExpiredException;
import com.urlshortener.exception.UrlNotFoundException;
import com.urlshortener.repository.ClickEventRepository;
import com.urlshortener.repository.ShortUrlRepository;
import com.urlshortener.util.Base62Encoder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShortUrlServiceTest {

    @Mock
    private ShortUrlRepository shortUrlRepository;

    @Mock
    private ClickEventRepository clickEventRepository;

    @Mock
    private UrlCacheService urlCacheService;

    @Mock
    private ClickTrackingService clickTrackingService;

    private ShortUrlService shortUrlService;

    @BeforeEach
    void setUp() {
        shortUrlService = new ShortUrlService(
                shortUrlRepository,
                clickEventRepository,
                new Base62Encoder(),
                urlCacheService,
                clickTrackingService
        );
        ReflectionTestUtils.setField(shortUrlService, "baseUrl", "http://localhost:8080");
    }

    @Test
    void createsShortUrlUsingBase62OfAutoIncrementId() {
        when(shortUrlRepository.saveAndFlush(any(ShortUrl.class))).thenAnswer(inv -> {
            ShortUrl arg = inv.getArgument(0);
            arg.setId(125L);
            arg.setCreatedAt(Instant.now());
            return arg;
        });
        when(shortUrlRepository.save(any(ShortUrl.class))).thenAnswer(inv -> inv.getArgument(0));

        ShortUrlResponse response = shortUrlService.createShortUrl(
                new CreateShortUrlRequest("https://example.com/docs", null, null));

        assertThat(response.shortCode()).isEqualTo("21");
        assertThat(response.shortUrl()).isEqualTo("http://localhost:8080/21");
        assertThat(response.originalUrl()).isEqualTo("https://example.com/docs");
    }

    @Test
    void rejectsDuplicateCustomAliasWithConflict() {
        when(shortUrlRepository.existsByShortCode("myalias")).thenReturn(true);

        assertThatThrownBy(() -> shortUrlService.createShortUrl(
                new CreateShortUrlRequest("https://example.com", "myalias", null)))
                .isInstanceOf(AliasAlreadyExistsException.class);
    }

    @Test
    void rejectsNonHttpUrl() {
        assertThatThrownBy(() -> shortUrlService.createShortUrl(
                new CreateShortUrlRequest("ftp://example.com/file", null, null)))
                .isInstanceOf(InvalidUrlException.class);
    }

    @Test
    void returnsCachedUrlWithoutHittingDatabaseAndRecordsClick() {
        when(urlCacheService.get("abc1"))
                .thenReturn(Optional.of(new CachedShortUrl(10L, "https://cached.example.com", null)));

        String resolved = shortUrlService.resolveForRedirect("abc1", "127.0.0.1", "curl/8.0", "https://ref.test");

        assertThat(resolved).isEqualTo("https://cached.example.com");
        verifyNoInteractions(shortUrlRepository);
        verify(clickTrackingService).recordClick(
                eq(10L), eq("abc1"), eq("127.0.0.1"), eq("curl/8.0"), eq("https://ref.test"), any(Instant.class));
    }

    @Test
    void loadsFromDatabaseAndCachesOnCacheMiss() {
        ShortUrl entity = ShortUrl.builder()
                .id(11L)
                .shortCode("abc2")
                .originalUrl("https://db.example.com")
                .build();
        when(urlCacheService.get("abc2")).thenReturn(Optional.empty());
        when(shortUrlRepository.findByShortCode("abc2")).thenReturn(Optional.of(entity));

        String resolved = shortUrlService.resolveForRedirect("abc2", "10.0.0.1", "Mozilla/5.0", null);

        assertThat(resolved).isEqualTo("https://db.example.com");
        verify(urlCacheService).put(entity);
        verify(clickTrackingService).recordClick(
                eq(11L), eq("abc2"), eq("10.0.0.1"), eq("Mozilla/5.0"), eq(null), any(Instant.class));
    }

    @Test
    void throwsNotFoundWhenMissingInCacheAndDb() {
        when(urlCacheService.get("missing")).thenReturn(Optional.empty());
        when(shortUrlRepository.findByShortCode("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> shortUrlService.resolveForRedirect("missing", "127.0.0.1", null, null))
                .isInstanceOf(UrlNotFoundException.class);
    }

    @Test
    void aggregatesStatsWithPendingRedisClicks() {
        ShortUrl entity = ShortUrl.builder()
                .id(20L)
                .shortCode("stat1")
                .originalUrl("https://stats.example.com")
                .totalClicks(15L)
                .build();
        when(shortUrlRepository.findByShortCode("stat1")).thenReturn(Optional.of(entity));
        when(clickTrackingService.getPendingClicks("stat1")).thenReturn(4L);

        LocalDate today = LocalDate.now();
        when(clickEventRepository.findDailyClicks(eq(20L), any(Instant.class)))
                .thenReturn(List.of(new ClickEventRepository.DailyClickProjection() {
                    @Override
                    public Date getClickDate() {
                        return Date.valueOf(today);
                    }

                    @Override
                    public long getClicks() {
                        return 19L;
                    }
                }));
        when(clickEventRepository.findTopReferrers(20L))
                .thenReturn(List.of(labelCount("Direct", 12L)));
        when(clickEventRepository.findTopUserAgents(20L))
                .thenReturn(List.of(labelCount("Chrome · Windows · Desktop", 19L)));
        when(clickEventRepository.findTopLocations(20L))
                .thenReturn(List.of(labelCount("Bengaluru, India", 19L)));

        UrlStatsResponse stats = shortUrlService.getStats("stat1", 7);

        assertThat(stats.totalClicks()).isEqualTo(19L);
        assertThat(stats.clicksPerDay()).hasSize(1);
        assertThat(stats.clicksPerDay().get(0).date()).isEqualTo(today);
        assertThat(stats.topReferrers().get(0).value()).isEqualTo("Direct");
        assertThat(stats.topUserAgents().get(0).value()).isEqualTo("Chrome · Windows · Desktop");
        assertThat(stats.topLocations().get(0).value()).isEqualTo("Bengaluru, India");
    }

    @Test
    void listsPaginatedUrlsWithCombinedClicks() {
        ShortUrl entity = ShortUrl.builder()
                .id(30L)
                .shortCode("p1")
                .originalUrl("https://page.example.com")
                .createdAt(Instant.now())
                .totalClicks(5L)
                .build();
        when(shortUrlRepository.findAll(PageRequest.of(0, 10)))
                .thenReturn(new PageImpl<>(List.of(entity), PageRequest.of(0, 10), 1));
        when(clickTrackingService.getPendingClicks("p1")).thenReturn(2L);

        PagedResponse<ShortUrlSummaryResponse> page = shortUrlService.listShortUrls(PageRequest.of(0, 10));

        assertThat(page.content()).hasSize(1);
        assertThat(page.content().get(0).totalClicks()).isEqualTo(7L);
        assertThat(page.totalElements()).isEqualTo(1L);
    }

    @Test
    void throwsLinkExpiredWhenDatabaseRecordIsExpired() {
        ShortUrl expired = ShortUrl.builder()
                .id(40L)
                .shortCode("expdb")
                .originalUrl("https://expired.example.com")
                .expiresAt(Instant.now().minusSeconds(60))
                .build();
        when(urlCacheService.get("expdb")).thenReturn(Optional.empty());
        when(shortUrlRepository.findByShortCode("expdb")).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> shortUrlService.resolveForRedirect("expdb", "127.0.0.1", null, null))
                .isInstanceOf(LinkExpiredException.class);
        verify(urlCacheService).get("expdb");
        verifyNoInteractions(clickTrackingService);
    }

    @Test
    void evictsAndThrowsLinkExpiredWhenCachedRecordIsExpired() {
        CachedShortUrl expiredCached = new CachedShortUrl(
                41L, "https://expired-cache.example.com", Instant.now().minusSeconds(5));
        when(urlCacheService.get("expcache")).thenReturn(Optional.of(expiredCached));

        assertThatThrownBy(() -> shortUrlService.resolveForRedirect("expcache", "127.0.0.1", null, null))
                .isInstanceOf(LinkExpiredException.class);
        verify(urlCacheService).evict("expcache");
        verifyNoInteractions(shortUrlRepository, clickTrackingService);
    }

    @Test
    void deletesFromDbAndEvictsRedisOnDelete() {
        ShortUrl entity = ShortUrl.builder()
                .id(50L)
                .shortCode("del1")
                .originalUrl("https://delete.example.com")
                .build();
        when(shortUrlRepository.findByShortCode("del1")).thenReturn(Optional.of(entity));

        shortUrlService.deleteShortUrl("del1");

        verify(shortUrlRepository).delete(entity);
        verify(urlCacheService).evict("del1");
        verify(clickTrackingService).deleteCounter("del1");
    }

    @Test
    void throwsNotFoundWhenDeletingMissingShortCode() {
        when(shortUrlRepository.findByShortCode("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> shortUrlService.deleteShortUrl("nope"))
                .isInstanceOf(UrlNotFoundException.class);
    }

    private ClickEventRepository.LabelCountProjection labelCount(String label, long clicks) {
        return new ClickEventRepository.LabelCountProjection() {
            @Override
            public String getLabel() {
                return label;
            }

            @Override
            public long getClicks() {
                return clicks;
            }
        };
    }
}
