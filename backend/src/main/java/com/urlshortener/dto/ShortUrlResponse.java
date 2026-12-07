package com.urlshortener.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "Created short URL details")
public record ShortUrlResponse(
        @Schema(example = "springBoot25")
        String shortCode,

        @Schema(example = "http://localhost:8080/springBoot25")
        String shortUrl,

        @Schema(example = "https://spring.io/projects/spring-boot")
        String originalUrl,

        @Schema(example = "2026-12-07T16:45:00Z")
        Instant createdAt,

        @Schema(example = "2027-01-01T00:00:00Z")
        Instant expiresAt
) {
}
