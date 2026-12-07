package com.urlshortener.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;

@Schema(description = "Request payload to create a shortened URL")
public record CreateShortUrlRequest(
        @Schema(description = "Destination HTTP or HTTPS URL", example = "https://spring.io/projects/spring-boot")
        @NotBlank(message = "originalUrl is required")
        @Size(max = 2048, message = "originalUrl must not exceed 2048 characters")
        @Pattern(
                regexp = "^https?://.+",
                message = "originalUrl must start with http:// or https://"
        )
        String originalUrl,

        @Schema(description = "Optional custom alias (4-20 alphanumeric characters)", example = "springBoot25")
        @Pattern(
                regexp = "^[a-zA-Z0-9]{4,20}$",
                message = "customAlias must be 4-20 alphanumeric characters"
        )
        String customAlias,

        @Schema(description = "Optional expiration timestamp in ISO-8601 UTC format (must be in the future)",
                example = "2027-01-01T00:00:00Z")
        @Future(message = "expiresAt must be in the future")
        Instant expiresAt
) {
}
