package com.urlshortener.config;

import com.urlshortener.controller.ShortUrlController;
import com.urlshortener.dto.CreateShortUrlRequest;
import com.urlshortener.exception.RateLimitExceededException;
import com.urlshortener.service.RateLimitService;
import com.urlshortener.util.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RateLimitInterceptorTest {

    @Mock
    private RateLimitService rateLimitService;

    @Mock
    private ShortUrlController dummyController;

    private RateLimitProperties properties;
    private RateLimitInterceptor interceptor;

    @BeforeEach
    void setUp() {
        properties = new RateLimitProperties();
        properties.setCreatePerMinute(10);
        properties.setRedirectPerMinute(100);
        interceptor = new RateLimitInterceptor(rateLimitService, properties, new ClientIpResolver());
    }

    @Test
    void enforcesCreateLimitAndSetsRetryAfterHeader() throws Exception {
        Method method = ShortUrlController.class.getMethod("createShortUrl", CreateShortUrlRequest.class);
        HandlerMethod handlerMethod = new HandlerMethod(dummyController, method);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/urls");
        request.setRemoteAddr("192.168.1.50");
        MockHttpServletResponse response = new MockHttpServletResponse();

        when(rateLimitService.checkLimit("create", "192.168.1.50", 10L))
                .thenReturn(new RateLimitService.RateLimitDecision(false, 25L));

        assertThatThrownBy(() -> interceptor.preHandle(request, response, handlerMethod))
                .isInstanceOf(RateLimitExceededException.class);
        assertThat(response.getHeader("Retry-After")).isEqualTo("25");
    }

    @Test
    void allowsRedirectWithinLimit() throws Exception {
        Method method = ShortUrlController.class.getMethod("redirect", String.class, HttpServletRequest.class);
        HandlerMethod handlerMethod = new HandlerMethod(dummyController, method);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/abc1");
        request.addHeader("X-Forwarded-For", "10.20.30.40, 10.0.0.1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        when(rateLimitService.checkLimit("redirect", "10.20.30.40", 100L))
                .thenReturn(RateLimitService.RateLimitDecision.allowedDecision());

        assertThat(interceptor.preHandle(request, response, handlerMethod)).isTrue();
    }
}
