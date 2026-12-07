package com.urlshortener.dto;

import java.time.Instant;

public record ShortUrlSummaryResponse(
        String shortCode,
        String shortUrl,
        String originalUrl,
        Instant createdAt,
        Instant expiresAt,
        long totalClicks
) {
}
