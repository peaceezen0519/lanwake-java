package io.github.peaceezen0519.lanwake;

import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * The hardware address of a network card.
 *
 * @param text the address in lower case with colons, such as {@code 00:1a:2b:3c:4d:5e}
 */
record MacAddress(String text) {
    private static final Pattern FORMAT =
            Pattern.compile(
                    "\\p{XDigit}{12}"
                            + "|\\p{XDigit}{2}([:-])\\p{XDigit}{2}(?:\\1\\p{XDigit}{2}){4}"
                            + "|\\p{XDigit}{4}(?:\\.\\p{XDigit}{4}){2}");

    /**
     * Reads the usual ways to write an address: with colons, with dashes, as {@code
     * 001a.2b3c.4d5e}, or without separators.
     *
     * @throws IllegalArgumentException if the text is not the address of a single device
     */
    static MacAddress parse(String text) {
        if (!FORMAT.matcher(text).matches()) {
            throw new IllegalArgumentException(
                    "'" + text + "' is not a MAC address such as 00:1a:2b:3c:4d:5e");
        }
        byte[] bytes = HexFormat.of().parseHex(text.replaceAll("[:.-]", ""));
        if ((bytes[0] & 1) != 0) {
            throw new IllegalArgumentException(
                    "'" + text + "' is the address of a group, not of a single device");
        }
        return new MacAddress(HexFormat.ofDelimiter(":").formatHex(bytes));
    }

    static boolean isValid(String text) {
        try {
            parse(text);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    byte[] bytes() {
        return HexFormat.ofDelimiter(":").parseHex(text);
    }

    /** The message that wakes the device: six bytes of 0xff, and the address 16 times. */
    byte[] magicPacket() {
        byte[] packet = new byte[6 + 16 * 6];
        for (int i = 0; i < 6; i++) {
            packet[i] = (byte) 0xff;
        }
        for (int i = 6; i < packet.length; i += 6) {
            System.arraycopy(bytes(), 0, packet, i, 6);
        }
        return packet;
    }
}
