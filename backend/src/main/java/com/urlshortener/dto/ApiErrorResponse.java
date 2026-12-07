package com.urlshortener.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "Standard error response payload")
public record ApiErrorResponse(
        @Schema(example = "2026-12-07T16:45:00Z")
        Instant timestamp,

        @Schema(example = "404")
        int status,

        @Schema(example = "Not Found")
        String error,

        @Schema(example = "Short URL not found: abc123")
        String message,

        @Schema(example = "/abc123")
        String path
) {
}
