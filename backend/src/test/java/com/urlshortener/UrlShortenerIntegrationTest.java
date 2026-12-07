package com.urlshortener;

import com.urlshortener.dto.CreateShortUrlRequest;
import com.urlshortener.dto.ShortUrlResponse;
import com.urlshortener.entity.ShortUrl;
import com.urlshortener.repository.ClickEventRepository;
import com.urlshortener.repository.ShortUrlRepository;
import com.urlshortener.scheduler.ClickFlushScheduler;
import com.urlshortener.service.ClickTrackingService;
import com.urlshortener.service.UrlCacheService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.net.HttpURLConnection;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@TestPropertySource(properties = {
        "app.rate-limit.create-per-minute=5",
        "app.rate-limit.redirect-per-minute=20",
        "app.geoip.enabled=false"
})
class UrlShortenerIntegrationTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.4"))
            .withDatabaseName("urlshortener")
            .withUsername("testuser")
            .withPassword("testpass");

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ShortUrlRepository shortUrlRepository;

    @Autowired
    private ClickEventRepository clickEventRepository;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private ClickFlushScheduler clickFlushScheduler;

    private TestRestTemplate noRedirectRestTemplate;

    @BeforeEach
    void setUp() {
        clickEventRepository.deleteAll();
        shortUrlRepository.deleteAll();
        var connectionFactory = redisTemplate.getConnectionFactory();
        if (connectionFactory != null) {
            try (var conn = connectionFactory.getConnection()) {
                conn.serverCommands().flushDb();
            }
        }

        noRedirectRestTemplate = new TestRestTemplate();
        noRedirectRestTemplate.getRestTemplate().setRequestFactory(new SimpleClientHttpRequestFactory() {
            @Override
            protected void prepareConnection(HttpURLConnection connection, String httpMethod) {
                connection.setInstanceFollowRedirects(false);
            }
        });
        noRedirectRestTemplate.setUriTemplateHandler(restTemplate.getRestTemplate().getUriTemplateHandler());
    }

    @Test
    void createRedirectCacheMissThenHitAndStats() {
        HttpHeaders createHeaders = new HttpHeaders();
        createHeaders.set("X-Forwarded-For", "198.51.100.1");
        ResponseEntity<ShortUrlResponse> created = restTemplate.exchange(
                "/api/urls",
                HttpMethod.POST,
                new HttpEntity<>(new CreateShortUrlRequest("https://example.org/docs", "docs2026", null), createHeaders),
                ShortUrlResponse.class
        );

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(created.getBody()).isNotNull();
        String shortCode = created.getBody().shortCode();
        assertThat(shortCode).isEqualTo("docs2026");

        // Cache should be empty prior to first redirect
        assertThat(redisTemplate.hasKey(UrlCacheService.cacheKey(shortCode))).isFalse();

        // First redirect -> cache miss -> loads from MySQL and populates Redis cache
        HttpHeaders redirectHeaders = new HttpHeaders();
        redirectHeaders.set("X-Forwarded-For", "198.51.100.1");
        redirectHeaders.set(HttpHeaders.USER_AGENT, "IntegrationTestAgent/1.0");
        redirectHeaders.set(HttpHeaders.REFERER, "https://news.ycombinator.com");

        ResponseEntity<Void> firstRedirect = noRedirectRestTemplate.exchange(
                "/" + shortCode, HttpMethod.GET, new HttpEntity<>(redirectHeaders), Void.class);
        assertThat(firstRedirect.getStatusCode()).isEqualTo(HttpStatus.FOUND);
        assertThat(firstRedirect.getHeaders().getLocation()).hasToString("https://example.org/docs");
        assertThat(redisTemplate.hasKey(UrlCacheService.cacheKey(shortCode))).isTrue();

        // Second redirect -> cache hit
        ResponseEntity<Void> secondRedirect = noRedirectRestTemplate.exchange(
                "/" + shortCode, HttpMethod.GET, new HttpEntity<>(redirectHeaders), Void.class);
        assertThat(secondRedirect.getStatusCode()).isEqualTo(HttpStatus.FOUND);

        // Wait for async click tracking to finish writing both clicks
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            assertThat(clickEventRepository.count()).isEqualTo(2);
            assertThat(redisTemplate.opsForValue().get(ClickTrackingService.counterKey(shortCode))).isEqualTo("2");
        });

        // Flush Redis counters into MySQL and verify stats
        clickFlushScheduler.flushClickCounters();
        assertThat(redisTemplate.hasKey(ClickTrackingService.counterKey(shortCode))).isFalse();
        assertThat(shortUrlRepository.findByShortCode(shortCode).orElseThrow().getTotalClicks()).isEqualTo(2L);

        ResponseEntity<Map> stats = restTemplate.getForEntity("/api/urls/{code}/stats?days=7", Map.class, shortCode);
        assertThat(stats.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(stats.getBody()).containsEntry("shortCode", shortCode);
        assertThat(((Number) stats.getBody().get("totalClicks")).longValue()).isEqualTo(2L);
        assertThat((java.util.List<?>) stats.getBody().get("topLocations")).isNotEmpty();

        // Duplicate custom alias returns 409 Conflict
        ResponseEntity<Map> duplicate = restTemplate.exchange(
                "/api/urls",
                HttpMethod.POST,
                new HttpEntity<>(new CreateShortUrlRequest("https://example.org/other", "docs2026", null), createHeaders),
                Map.class
        );
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        // Paginated listing returns the link with totalClicks = 2
        ResponseEntity<Map> listResponse = restTemplate.getForEntity("/api/urls?page=0&size=10", Map.class);
        assertThat(listResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Number) listResponse.getBody().get("totalElements")).longValue()).isEqualTo(1L);

        // Actuator health reports UP
        ResponseEntity<Map> health = restTemplate.getForEntity("/actuator/health", Map.class);
        assertThat(health.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(health.getBody()).containsEntry("status", "UP");
    }

    @Test
    void expiredLinkReturns410Gone() {
        shortUrlRepository.save(ShortUrl.builder()
                .shortCode("exp2026")
                .originalUrl("https://example.org/expired")
                .expiresAt(Instant.now().minusSeconds(30))
                .build());

        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Forwarded-For", "198.51.100.2");
        ResponseEntity<Map> response = noRedirectRestTemplate.exchange(
                "/exp2026", HttpMethod.GET, new HttpEntity<>(headers), Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.GONE);
        assertThat(response.getBody()).containsEntry("status", 410);
        assertThat(redisTemplate.hasKey(UrlCacheService.cacheKey("exp2026"))).isFalse();
    }

    @Test
    void rateLimitReturns429WithRetryAfterHeader() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Forwarded-For", "198.51.100.3");

        for (int i = 0; i < 5; i++) {
            ResponseEntity<ShortUrlResponse> ok = restTemplate.exchange(
                    "/api/urls",
                    HttpMethod.POST,
                    new HttpEntity<>(new CreateShortUrlRequest("https://example.org/" + i, null, null), headers),
                    ShortUrlResponse.class
            );
            assertThat(ok.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        }

        ResponseEntity<Map> limited = restTemplate.exchange(
                "/api/urls",
                HttpMethod.POST,
                new HttpEntity<>(new CreateShortUrlRequest("https://example.org/over", null, null), headers),
                Map.class
        );
        assertThat(limited.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(limited.getHeaders().getFirst("Retry-After")).isNotBlank();
        assertThat(limited.getBody()).containsEntry("status", 429);
    }

    @Test
    void deleteRemovesFromMySqlAndEvictsRedisCache() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Forwarded-For", "198.51.100.4");

        ResponseEntity<ShortUrlResponse> created = restTemplate.exchange(
                "/api/urls",
                HttpMethod.POST,
                new HttpEntity<>(new CreateShortUrlRequest("https://example.org/todelete", "del2026", null), headers),
                ShortUrlResponse.class
        );
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        // Populate cache via redirect
        ResponseEntity<Void> redirect = noRedirectRestTemplate.exchange(
                "/del2026", HttpMethod.GET, new HttpEntity<>(headers), Void.class);
        assertThat(redirect.getStatusCode()).isEqualTo(HttpStatus.FOUND);
        assertThat(redisTemplate.hasKey(UrlCacheService.cacheKey("del2026"))).isTrue();

        // Delete
        ResponseEntity<Void> deleted = restTemplate.exchange(
                "/api/urls/del2026", HttpMethod.DELETE, HttpEntity.EMPTY, Void.class);
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(redisTemplate.hasKey(UrlCacheService.cacheKey("del2026"))).isFalse();
        assertThat(shortUrlRepository.findByShortCode("del2026")).isEmpty();

        ResponseEntity<Map> afterDelete = noRedirectRestTemplate.exchange(
                "/del2026", HttpMethod.GET, new HttpEntity<>(headers), Map.class);
        assertThat(afterDelete.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
