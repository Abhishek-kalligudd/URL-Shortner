package com.urlshortener.util;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class ClientIpResolverTest {

    private final ClientIpResolver resolver = new ClientIpResolver();

    @Test
    void prefersFirstIpInXForwardedFor() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-For", "203.0.113.10, 10.0.0.1");
        request.setRemoteAddr("127.0.0.1");

        assertThat(resolver.resolve(request)).isEqualTo("203.0.113.10");
    }

    @Test
    void fallsBackToXRealIpThenRemoteAddr() {
        MockHttpServletRequest withRealIp = new MockHttpServletRequest();
        withRealIp.addHeader("X-Real-IP", "198.51.100.7");
        withRealIp.setRemoteAddr("127.0.0.1");
        assertThat(resolver.resolve(withRealIp)).isEqualTo("198.51.100.7");

        MockHttpServletRequest remoteOnly = new MockHttpServletRequest();
        remoteOnly.setRemoteAddr("192.0.2.5");
        assertThat(resolver.resolve(remoteOnly)).isEqualTo("192.0.2.5");
    }
}
