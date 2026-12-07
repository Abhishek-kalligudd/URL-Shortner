package com.urlshortener.util;

import org.springframework.stereotype.Component;

import java.util.Locale;

@Component
public class UserAgentParser {

    public ParsedUserAgent parse(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return new ParsedUserAgent("Unknown", "Unknown", "Unknown");
        }

        String lower = userAgent.toLowerCase(Locale.ROOT);
        String browser = detectBrowser(lower);
        String os = detectOs(lower);
        String deviceType = detectDeviceType(lower, os);

        return new ParsedUserAgent(browser, os, deviceType);
    }

    private String detectBrowser(String lower) {
        if (lower.contains("edg/") || lower.contains("edge/")) {
            return "Edge";
        }
        if (lower.contains("opr/") || lower.contains("opera")) {
            return "Opera";
        }
        if (lower.contains("chrome/") || lower.contains("crios/")) {
            return "Chrome";
        }
        if (lower.contains("firefox/") || lower.contains("fxios/")) {
            return "Firefox";
        }
        if (lower.contains("safari/") && !lower.contains("chrome")) {
            return "Safari";
        }
        if (lower.contains("curl/")) {
            return "curl";
        }
        if (lower.contains("postman")) {
            return "Postman";
        }
        if (isBot(lower)) {
            return "Bot";
        }
        return "Other";
    }

    private String detectOs(String lower) {
        if (lower.contains("windows")) {
            return "Windows";
        }
        if (lower.contains("iphone") || lower.contains("ipad") || lower.contains("ipod")) {
            return "iOS";
        }
        if (lower.contains("android")) {
            return "Android";
        }
        if (lower.contains("mac os x") || lower.contains("macintosh")) {
            return "macOS";
        }
        if (lower.contains("linux")) {
            return "Linux";
        }
        return "Unknown";
    }

    private String detectDeviceType(String lower, String os) {
        if (isBot(lower) || lower.contains("curl/") || lower.contains("postman") || lower.contains("wget")) {
            return "Bot";
        }
        if (lower.contains("ipad") || lower.contains("tablet")) {
            return "Tablet";
        }
        if (lower.contains("mobile") || lower.contains("iphone") || "iOS".equals(os) || "Android".equals(os)) {
            return "Mobile";
        }
        if ("Windows".equals(os) || "macOS".equals(os) || "Linux".equals(os)) {
            return "Desktop";
        }
        return "Unknown";
    }

    private boolean isBot(String lower) {
        return lower.contains("bot") || lower.contains("crawler") || lower.contains("spider");
    }

    public record ParsedUserAgent(String browser, String os, String deviceType) {
    }
}
