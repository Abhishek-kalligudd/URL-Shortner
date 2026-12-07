package com.urlshortener.config;

import com.urlshortener.controller.ShortUrlController;
import com.urlshortener.exception.RateLimitExceededException;
import com.urlshortener.service.RateLimitService;
import com.urlshortener.util.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
@RequiredArgsConstructor
public class RateLimitInterceptor implements HandlerInterceptor {

    private final RateLimitService rateLimitService;
    private final RateLimitProperties rateLimitProperties;
    private final ClientIpResolver clientIpResolver;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }
        if (!ShortUrlController.class.equals(handlerMethod.getBeanType())) {
            return true;
        }

        String methodName = handlerMethod.getMethod().getName();
        String action;
        long limit;
        if ("createShortUrl".equals(methodName)) {
            action = "create";
            limit = rateLimitProperties.getCreatePerMinute();
        } else if ("redirect".equals(methodName)) {
            action = "redirect";
            limit = rateLimitProperties.getRedirectPerMinute();
        } else {
            return true;
        }

        String clientIp = clientIpResolver.resolve(request);
        RateLimitService.RateLimitDecision decision = rateLimitService.checkLimit(action, clientIp, limit);
        if (!decision.allowed()) {
            response.setHeader("Retry-After", String.valueOf(decision.retryAfterSeconds()));
            throw new RateLimitExceededException(decision.retryAfterSeconds());
        }
        return true;
    }
}
