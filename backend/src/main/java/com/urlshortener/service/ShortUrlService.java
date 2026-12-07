package com.urlshortener.service;

import com.urlshortener.dto.CachedShortUrl;
import com.urlshortener.dto.CreateShortUrlRequest;
import com.urlshortener.dto.DailyClicks;
import com.urlshortener.dto.MetricCount;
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
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ShortUrlService {

    private final ShortUrlRepository shortUrlRepository;
    private final ClickEventRepository clickEventRepository;
    private final Base62Encoder base62Encoder;
    private final UrlCacheService urlCacheService;
    private final ClickTrackingService clickTrackingService;

    @Value("${app.base-url:http://localhost:8080}")
    private String baseUrl;

    private static final java.util.Set<String> RESERVED_ALIASES =
            java.util.Set.of("api", "actuator", "error", "swagger", "v3", "health");

    @Transactional
    public ShortUrlResponse createShortUrl(CreateShortUrlRequest request) {
        validateHttpUrl(request.originalUrl());

        String customAlias = request.customAlias() != null ? request.customAlias().trim() : null;
        if (customAlias != null && !customAlias.isEmpty()) {
            if (RESERVED_ALIASES.contains(customAlias.toLowerCase())) {
                throw new InvalidUrlException("Custom alias is reserved: " + customAlias);
            }
            if (shortUrlRepository.existsByShortCode(customAlias)) {
                throw new AliasAlreadyExistsException(customAlias);
            }
            ShortUrl entity = ShortUrl.builder()
                    .shortCode(customAlias)
                    .originalUrl(request.originalUrl())
                    .expiresAt(request.expiresAt())
                    .build();
            try {
                ShortUrl saved = shortUrlRepository.saveAndFlush(entity);
                return toResponse(saved);
            } catch (DataIntegrityViolationException ex) {
                throw new AliasAlreadyExistsException(customAlias);
            }
        }

        // Insert with a temporary non-alphanumeric placeholder so MySQL assigns the auto-increment ID,
        // then derive the Base62 short code from that ID.
        String tempPlaceholder = "~" + UUID.randomUUID().toString().replace("-", "").substring(0, 18);
        ShortUrl entity = ShortUrl.builder()
                .shortCode(tempPlaceholder)
                .originalUrl(request.originalUrl())
                .expiresAt(request.expiresAt())
                .build();

        ShortUrl saved = shortUrlRepository.saveAndFlush(entity);
        String generatedCode = base62Encoder.encode(saved.getId());
        saved.setShortCode(generatedCode);
        ShortUrl updated = shortUrlRepository.save(saved);
        return toResponse(updated);
    }

    @Transactional(readOnly = true)
    public String resolveForRedirect(String shortCode, String ipAddress, String userAgent, String referrer) {
        Instant now = Instant.now();
        Optional<CachedShortUrl> cached = urlCacheService.get(shortCode);

        Long urlId;
        String originalUrl;
        if (cached.isPresent()) {
            CachedShortUrl entry = cached.get();
            if (entry.expiresAt() != null && !entry.expiresAt().isAfter(now)) {
                urlCacheService.evict(shortCode);
                throw new LinkExpiredException(shortCode);
            }
            urlId = entry.id();
            originalUrl = entry.originalUrl();
        } else {
            ShortUrl shortUrl = shortUrlRepository.findByShortCode(shortCode)
                    .orElseThrow(() -> new UrlNotFoundException(shortCode));
            if (shortUrl.isExpired(now)) {
                throw new LinkExpiredException(shortCode);
            }
            urlCacheService.put(shortUrl);
            urlId = shortUrl.getId();
            originalUrl = shortUrl.getOriginalUrl();
        }

        clickTrackingService.recordClick(urlId, shortCode, ipAddress, userAgent, referrer, now);
        return originalUrl;
    }

    @Transactional
    public void deleteShortUrl(String shortCode) {
        ShortUrl shortUrl = shortUrlRepository.findByShortCode(shortCode)
                .orElseThrow(() -> new UrlNotFoundException(shortCode));
        shortUrlRepository.delete(shortUrl);
        urlCacheService.evict(shortCode);
        clickTrackingService.deleteCounter(shortCode);
    }

    @Transactional(readOnly = true)
    public UrlStatsResponse getStats(String shortCode, int days) {
        if (days < 1 || days > 90) {
            throw new IllegalArgumentException("days must be between 1 and 90");
        }
        ShortUrl shortUrl = shortUrlRepository.findByShortCode(shortCode)
                .orElseThrow(() -> new UrlNotFoundException(shortCode));

        Instant since = Instant.now().minus(days, ChronoUnit.DAYS);
        List<DailyClicks> dailyClicks = clickEventRepository.findDailyClicks(shortUrl.getId(), since)
                .stream()
                .map(p -> new DailyClicks(p.getClickDate().toLocalDate(), p.getClicks()))
                .toList();

        List<MetricCount> topReferrers = clickEventRepository.findTopReferrers(shortUrl.getId())
                .stream()
                .map(p -> new MetricCount(p.getLabel(), p.getClicks()))
                .toList();

        List<MetricCount> topUserAgents = clickEventRepository.findTopUserAgents(shortUrl.getId())
                .stream()
                .map(p -> new MetricCount(p.getLabel(), p.getClicks()))
                .toList();

        List<MetricCount> topLocations = clickEventRepository.findTopLocations(shortUrl.getId())
                .stream()
                .map(p -> new MetricCount(p.getLabel(), p.getClicks()))
                .toList();

        long totalClicks = shortUrl.getTotalClicks() + clickTrackingService.getPendingClicks(shortCode);
        return new UrlStatsResponse(
                shortUrl.getShortCode(),
                shortUrl.getOriginalUrl(),
                totalClicks,
                dailyClicks,
                topReferrers,
                topUserAgents,
                topLocations
        );
    }

    @Transactional(readOnly = true)
    public PagedResponse<ShortUrlSummaryResponse> listShortUrls(Pageable pageable) {
        Page<ShortUrl> page = shortUrlRepository.findAll(pageable);
        List<ShortUrlSummaryResponse> content = page.getContent().stream()
                .map(entity -> new ShortUrlSummaryResponse(
                        entity.getShortCode(),
                        buildShortUrl(entity.getShortCode()),
                        entity.getOriginalUrl(),
                        entity.getCreatedAt(),
                        entity.getExpiresAt(),
                        entity.getTotalClicks() + clickTrackingService.getPendingClicks(entity.getShortCode())
                ))
                .toList();

        return new PagedResponse<>(
                content,
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.isLast()
        );
    }

    private void validateHttpUrl(String rawUrl) {
        try {
            URI uri = new URI(rawUrl);
            String scheme = uri.getScheme();
            if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
                throw new InvalidUrlException("URL must use http or https scheme");
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                throw new InvalidUrlException("URL must contain a valid host");
            }
        } catch (URISyntaxException ex) {
            throw new InvalidUrlException("Invalid URL format");
        }
    }

    private ShortUrlResponse toResponse(ShortUrl entity) {
        return new ShortUrlResponse(
                entity.getShortCode(),
                buildShortUrl(entity.getShortCode()),
                entity.getOriginalUrl(),
                entity.getCreatedAt(),
                entity.getExpiresAt()
        );
    }

    private String buildShortUrl(String shortCode) {
        String normalizedBase = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        return normalizedBase + "/" + shortCode;
    }
}
