// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.text;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Locale;
import org.junit.jupiter.api.Test;

class NumbersTest {

    @Test
    void germanUsesDots() {
        assertEquals("99.965.775", Numbers.format(99_965_775L, Locale.GERMAN));
    }

    @Test
    void englishUsesCommas() {
        assertEquals("12,480", Numbers.format(12_480L, Locale.ENGLISH));
    }

    @Test
    void smallNumbersStayPlain() {
        assertEquals("999", Numbers.format(999L, Locale.GERMAN));
    }

    @Test
    void negativeNumbersKeepTheirSign() {
        assertEquals("-1.234", Numbers.format(-1_234L, Locale.GERMAN));
    }

    @Test
    void missingLocaleFallsBackToRoot() {
        assertEquals("1,337", Numbers.format(1_337L, null));
    }
}
