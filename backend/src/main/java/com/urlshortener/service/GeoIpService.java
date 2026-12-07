package com.urlshortener.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.net.InetAddress;
import java.time.Duration;

@Slf4j
@Service
public class GeoIpService {

    private static final String GEO_CACHE_PREFIX = "geo:ip:";
    private static final Duration GEO_CACHE_TTL = Duration.ofHours(24);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;
    private final boolean enabled;

    @Autowired
    public GeoIpService(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            @Value("${app.geoip.enabled:true}") boolean enabled
    ) {
        this(redisTemplate, objectMapper, buildDefaultRestClient(), enabled);
    }

    GeoIpService(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            RestClient restClient,
            boolean enabled
    ) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.restClient = restClient;
        this.enabled = enabled;
    }

    private static RestClient buildDefaultRestClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1500);
        factory.setReadTimeout(1500);
        return RestClient.builder()
                .baseUrl("http://ip-api.com")
                .requestFactory(factory)
                .build();
    }

    public GeoLocation resolve(String ipAddress) {
        if (ipAddress == null || ipAddress.isBlank()) {
            return GeoLocation.unknown();
        }
        if (isPrivateOrLoopback(ipAddress)) {
            return new GeoLocation("Local Network", "Localhost");
        }

        String cacheKey = GEO_CACHE_PREFIX + ipAddress;
        String cachedJson = safeRedisGet(cacheKey);
        if (cachedJson != null) {
            try {
                return objectMapper.readValue(cachedJson, GeoLocation.class);
            } catch (JsonProcessingException ex) {
                log.debug("Invalid cached GeoIP entry for ip={}", ipAddress);
            }
        }

        if (!enabled) {
            return GeoLocation.unknown();
        }

        try {
            IpApiResponse apiResponse = restClient.get()
                    .uri("/json/{ip}?fields=status,country,city", ipAddress)
                    .retrieve()
                    .body(IpApiResponse.class);

            if (apiResponse != null && "success".equalsIgnoreCase(apiResponse.status())) {
                String country = blankToUnknown(apiResponse.country());
                String city = blankToUnknown(apiResponse.city());
                GeoLocation resolved = new GeoLocation(country, city);
                safeRedisSet(cacheKey, resolved);
                return resolved;
            }
        } catch (Exception ex) {
            log.debug("GeoIP lookup skipped/failed for ip={}: {}", ipAddress, ex.getMessage());
        }

        return GeoLocation.unknown();
    }

    private boolean isPrivateOrLoopback(String ipAddress) {
        try {
            InetAddress inet = InetAddress.getByName(ipAddress);
            return inet.isLoopbackAddress()
                    || inet.isSiteLocalAddress()
                    || inet.isLinkLocalAddress()
                    || inet.isAnyLocalAddress();
        } catch (Exception ex) {
            return false;
        }
    }

    private String safeRedisGet(String key) {
        try {
            return redisTemplate.opsForValue().get(key);
        } catch (Exception ex) {
            return null;
        }
    }

    private void safeRedisSet(String key, GeoLocation location) {
        try {
            redisTemplate.opsForValue().set(key, objectMapper.writeValueAsString(location), GEO_CACHE_TTL);
        } catch (Exception ex) {
            log.debug("Failed to cache GeoIP entry", ex);
        }
    }

    private String blankToUnknown(String value) {
        return (value == null || value.isBlank()) ? "Unknown" : value.trim();
    }

    public record GeoLocation(String country, String city) {
        public static GeoLocation unknown() {
            return new GeoLocation("Unknown", "Unknown");
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record IpApiResponse(String status, String country, String city) {
    }
}
