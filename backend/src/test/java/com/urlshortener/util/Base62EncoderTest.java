package com.urlshortener.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class Base62EncoderTest {

    private final Base62Encoder encoder = new Base62Encoder();

    @Test
    void encodesZeroAndSmallIntegers() {
        assertThat(encoder.encode(0)).isEqualTo("0");
        assertThat(encoder.encode(1)).isEqualTo("1");
        assertThat(encoder.encode(61)).isEqualTo("Z");
        assertThat(encoder.encode(62)).isEqualTo("10");
        assertThat(encoder.encode(125)).isEqualTo("21");
    }

    @Test
    void roundTripsLargeValues() {
        long[] values = {1L, 42L, 3844L, 123456789L, Long.MAX_VALUE / 2};
        for (long value : values) {
            String encoded = encoder.encode(value);
            assertThat(encoder.decode(encoded)).isEqualTo(value);
        }
    }

    @Test
    void rejectsNegativeAndInvalidInputs() {
        assertThatThrownBy(() -> encoder.encode(-1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> encoder.decode(""))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> encoder.decode("abc$"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
