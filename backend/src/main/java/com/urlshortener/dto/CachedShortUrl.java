package com.urlshortener.dto;

import java.time.Instant;

public record CachedShortUrl(
        Long id,
        String originalUrl,
        Instant expiresAt
) {
}
