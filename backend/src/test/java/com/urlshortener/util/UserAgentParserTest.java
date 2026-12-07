package com.urlshortener.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UserAgentParserTest {

    private final UserAgentParser parser = new UserAgentParser();

    @Test
    void parsesChromeOnWindowsAsDesktop() {
        String ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Safari/537.36";
        UserAgentParser.ParsedUserAgent parsed = parser.parse(ua);

        assertThat(parsed.browser()).isEqualTo("Chrome");
        assertThat(parsed.os()).isEqualTo("Windows");
        assertThat(parsed.deviceType()).isEqualTo("Desktop");
    }

    @Test
    void parsesEdgeAndSafariMobileAndCurl() {
        UserAgentParser.ParsedUserAgent edge = parser.parse(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/130.0.0.0 Safari/537.36 Edg/130.0.0.0");
        assertThat(edge.browser()).isEqualTo("Edge");
        assertThat(edge.os()).isEqualTo("Windows");
        assertThat(edge.deviceType()).isEqualTo("Desktop");

        UserAgentParser.ParsedUserAgent iphone = parser.parse(
                "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148 Safari/604.1");
        assertThat(iphone.browser()).isEqualTo("Safari");
        assertThat(iphone.os()).isEqualTo("iOS");
        assertThat(iphone.deviceType()).isEqualTo("Mobile");

        UserAgentParser.ParsedUserAgent curl = parser.parse("curl/8.5.0");
        assertThat(curl.browser()).isEqualTo("curl");
        assertThat(curl.deviceType()).isEqualTo("Bot");
    }
}
