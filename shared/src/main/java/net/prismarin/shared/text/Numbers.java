// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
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
