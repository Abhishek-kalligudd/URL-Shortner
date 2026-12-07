package com.urlshortener.controller;

import com.urlshortener.dto.ApiErrorResponse;
import com.urlshortener.dto.CreateShortUrlRequest;
import com.urlshortener.dto.PagedResponse;
import com.urlshortener.dto.ShortUrlResponse;
import com.urlshortener.dto.ShortUrlSummaryResponse;
import com.urlshortener.dto.UrlStatsResponse;
import com.urlshortener.service.ShortUrlService;
import com.urlshortener.util.ClientIpResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

@RestController
@RequiredArgsConstructor
@Tag(name = "URL Shortener", description = "Create, redirect, inspect analytics, list, and delete shortened URLs")
public class ShortUrlController {

    private final ShortUrlService shortUrlService;
    private final ClientIpResolver clientIpResolver;

    @Operation(
            summary = "Create a short URL",
            description = "Creates a shortened URL using Base62 auto-increment encoding or an optional custom alias."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Short URL created",
                    content = @Content(schema = @Schema(implementation = ShortUrlResponse.class))),
            @ApiResponse(responseCode = "400", description = "Validation or URL format error",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "Custom alias already exists",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "429", description = "Rate limit exceeded",
                    headers = @Header(name = "Retry-After", description = "Seconds until window reset"),
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    @PostMapping("/api/urls")
    public ResponseEntity<ShortUrlResponse> createShortUrl(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(examples = @ExampleObject(
                            name = "Create link with custom alias",
                            value = """
                                    {
                                      "originalUrl": "https://spring.io/projects/spring-boot",
                                      "customAlias": "springBoot25",
                                      "expiresAt": "2027-01-01T00:00:00Z"
                                    }
                                    """
                    ))
            )
            @Valid @RequestBody CreateShortUrlRequest request
    ) {
        ShortUrlResponse response = shortUrlService.createShortUrl(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @Operation(summary = "List short URLs (paginated)", description = "Returns a paginated list of short URLs with click totals.")
    @ApiResponse(responseCode = "200", description = "Paginated list returned")
    @GetMapping("/api/urls")
    public ResponseEntity<PagedResponse<ShortUrlSummaryResponse>> listShortUrls(
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(shortUrlService.listShortUrls(pageable));
    }

    @Operation(summary = "Get URL click analytics", description = "Returns total clicks, daily click counts, top referrers, and top user agents.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Analytics retrieved",
                    content = @Content(schema = @Schema(implementation = UrlStatsResponse.class))),
            @ApiResponse(responseCode = "404", description = "Short URL not found",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    @GetMapping("/api/urls/{shortCode}/stats")
    public ResponseEntity<UrlStatsResponse> getStats(
            @Parameter(description = "Short code or custom alias", example = "springBoot25")
            @PathVariable String shortCode,
            @Parameter(description = "Lookback window in days (1-90, typically 7 or 30)", example = "30")
            @RequestParam(defaultValue = "30") int days
    ) {
        return ResponseEntity.ok(shortUrlService.getStats(shortCode, days));
    }

    @Operation(summary = "Delete a short URL", description = "Deletes the short URL from MySQL and evicts its cache and counters from Redis.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Short URL deleted"),
            @ApiResponse(responseCode = "404", description = "Short URL not found",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    @DeleteMapping("/api/urls/{shortCode}")
    public ResponseEntity<Void> deleteShortUrl(
            @Parameter(description = "Short code or custom alias", example = "springBoot25")
            @PathVariable String shortCode
    ) {
        shortUrlService.deleteShortUrl(shortCode);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Redirect to original URL", description = "Resolves shortCode via Redis/MySQL, records the click asynchronously, and issues HTTP 302.")
    @ApiResponses({
            @ApiResponse(responseCode = "302", description = "Redirect to original URL",
                    headers = @Header(name = "Location", description = "Target URL")),
            @ApiResponse(responseCode = "404", description = "Short URL not found",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "410", description = "Short URL has expired",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "429", description = "Rate limit exceeded",
                    headers = @Header(name = "Retry-After", description = "Seconds until window reset"),
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    @GetMapping("/{shortCode:[a-zA-Z0-9]+}")
    public ResponseEntity<Void> redirect(
            @Parameter(description = "Short code or custom alias", example = "springBoot25")
            @PathVariable String shortCode,
            HttpServletRequest request
    ) {
        String ipAddress = clientIpResolver.resolve(request);
        String userAgent = request.getHeader(HttpHeaders.USER_AGENT);
        String referrer = request.getHeader(HttpHeaders.REFERER);

        String originalUrl = shortUrlService.resolveForRedirect(shortCode, ipAddress, userAgent, referrer);
        HttpHeaders headers = new HttpHeaders();
        headers.setLocation(URI.create(originalUrl));
        return ResponseEntity.status(HttpStatus.FOUND).headers(headers).build();
    }
}
