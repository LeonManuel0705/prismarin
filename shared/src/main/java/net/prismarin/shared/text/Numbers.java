package net.prismarin.shared.text;

import java.util.Locale;

public final class Numbers {

    private Numbers() {
        throw new AssertionError();
    }

    public static String format(long value, Locale locale) {
        return String.format(locale == null ? Locale.ROOT : locale, "%,d", value);
    }
}
