package io.github.peaceezen0519.lanwake;

import java.util.regex.Pattern;

/** A device with a name, so that nobody has to remember its address. */
record Device(String name, MacAddress mac) {
    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{Nd}_][\\p{L}\\p{Nd}_.-]*");

    /** @throws IllegalArgumentException if the name could not be told apart from other arguments */
    Device {
        if (!NAME.matcher(name).matches()) {
            throw new IllegalArgumentException(
                    "'" + name + "' is not a usable name. Use letters, digits, '_', '.' and '-'");
        }
        if (isMacAddress(name)) {
            throw new IllegalArgumentException("'" + name + "' is a MAC address, not a name");
        }
    }

    private static boolean isMacAddress(String text) {
        try {
            MacAddress.parse(text);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
