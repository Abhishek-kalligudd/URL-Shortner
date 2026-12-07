package com.urlshortener.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "Click analytics for a short URL")
public record UrlStatsResponse(
        @Schema(example = "springBoot25")
        String shortCode,

        @Schema(example = "https://spring.io/projects/spring-boot")
        String originalUrl,

        @Schema(example = "42")
        long totalClicks,

        List<DailyClicks> clicksPerDay,
        List<MetricCount> topReferrers,
        List<MetricCount> topUserAgents,
        List<MetricCount> topLocations
) {
}
