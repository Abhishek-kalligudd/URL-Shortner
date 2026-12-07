package com.urlshortener.util;

import org.springframework.stereotype.Component;

@Component
public class Base62Encoder {

    private static final String ALPHABET = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final int BASE = ALPHABET.length();

    public String encode(long value) {
        if (value < 0) {
            throw new IllegalArgumentException("Value to encode must be non-negative");
        }
        if (value == 0) {
            return String.valueOf(ALPHABET.charAt(0));
        }

        StringBuilder sb = new StringBuilder();
        long remaining = value;
        while (remaining > 0) {
            int remainder = (int) (remaining % BASE);
            sb.append(ALPHABET.charAt(remainder));
            remaining /= BASE;
        }
        return sb.reverse().toString();
    }

    public long decode(String shortCode) {
        if (shortCode == null || shortCode.isEmpty()) {
            throw new IllegalArgumentException("Short code must not be null or empty");
        }
        long result = 0;
        for (int i = 0; i < shortCode.length(); i++) {
            int index = ALPHABET.indexOf(shortCode.charAt(i));
            if (index < 0) {
                throw new IllegalArgumentException("Invalid Base62 character: " + shortCode.charAt(i));
            }
            result = result * BASE + index;
        }
        return result;
    }
}
