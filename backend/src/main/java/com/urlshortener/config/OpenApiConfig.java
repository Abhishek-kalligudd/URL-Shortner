package com.urlshortener.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI urlShortenerOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("URL Shortener with Analytics API")
                        .version("1.0.0")
                        .description("High-throughput URL shortener with Redis caching, async click analytics, "
                                + "link expiration, and fixed-window IP rate limiting.")
                        .contact(new Contact().name("URL Shortener Service")));
    }
}
