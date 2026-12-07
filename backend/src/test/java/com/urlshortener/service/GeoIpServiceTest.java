package com.urlshortener.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(MockitoExtension.class)
class GeoIpServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private MockRestServiceServer server;
    private GeoIpService geoIpService;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://ip-api.com");
        server = MockRestServiceServer.bindTo(builder).build();
        geoIpService = new GeoIpService(redisTemplate, new ObjectMapper(), builder.build(), true);
    }

    @Test
    void detectsPrivateAndLoopbackIpsWithoutExternalCall() {
        GeoIpService.GeoLocation local = geoIpService.resolve("127.0.0.1");
        GeoIpService.GeoLocation dockerBridge = geoIpService.resolve("172.18.0.1");

        assertThat(local.country()).isEqualTo("Local Network");
        assertThat(local.city()).isEqualTo("Localhost");
        assertThat(dockerBridge.country()).isEqualTo("Local Network");
        verifyNoInteractions(redisTemplate);
    }

    @Test
    void resolvesAndCachesPublicIpLookup() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("geo:ip:8.8.8.8")).thenReturn(null);

        server.expect(requestTo("http://ip-api.com/json/8.8.8.8?fields=status,country,city"))
                .andRespond(withSuccess("""
                        {"status":"success","country":"United States","city":"Ashburn"}
                        """, MediaType.APPLICATION_JSON));

        GeoIpService.GeoLocation resolved = geoIpService.resolve("8.8.8.8");

        assertThat(resolved.country()).isEqualTo("United States");
        assertThat(resolved.city()).isEqualTo("Ashburn");
        verify(valueOperations).set(eq("geo:ip:8.8.8.8"), org.mockito.ArgumentMatchers.contains("Ashburn"), any());
    }
}
