package com.urlshortener.dto;

public record MetricCount(
        String value,
        long clicks
) {
}
