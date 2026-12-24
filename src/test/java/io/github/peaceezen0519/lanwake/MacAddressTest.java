package io.github.peaceezen0519.lanwake;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MacAddressTest {
    @ParameterizedTest
    @ValueSource(
            strings = {
                "00:1a:2b:3c:4d:5e", "00-1A-2B-3C-4D-5E", "001a.2b3c.4d5e", "001A2B3C4D5E"
            })
    void readsTheUsualFormats(String text) {
        assertEquals("00:1a:2b:3c:4d:5e", MacAddress.parse(text).text());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "nas",
                "00:1a:2b:3c:4d",
                "00:1a:2b:3c:4d:5e:6f",
                "00:1a-2b:3c-4d:5e",
                "0:1a:2b:3c:4d:5e",
                "00:1a:2b:3c:4d:5g",
                " 00:1a:2b:3c:4d:5e",
                "ff:ff:ff:ff:ff:ff",
                "01:00:5e:00:00:01"
            })
    void rejectsAnythingElse(String text) {
        assertThrows(IllegalArgumentException.class, () -> MacAddress.parse(text));
    }

    @Test
    void magicPacket() {
        byte[] expected =
                HexFormat.of().parseHex("ff".repeat(6) + "001a2b3c4d5e".repeat(16));
        assertArrayEquals(expected, MacAddress.parse("00:1a:2b:3c:4d:5e").magicPacket());
    }
}
