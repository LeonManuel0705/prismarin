// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.warp;

import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

public record WarpCost(long amount, String currency) {

    public static final long MAX_AMOUNT = 1_000_000_000L;

    private static final Pattern CURRENCY = Pattern.compile("[a-z0-9_-]{1,32}");

    public WarpCost {
        if (amount < 0L || amount > MAX_AMOUNT) {
            throw new IllegalArgumentException("a warp cost is 0 to " + MAX_AMOUNT);
        }
        currency = Objects.requireNonNull(currency, "currency").strip().toLowerCase(Locale.ROOT);
        if (!CURRENCY.matcher(currency).matches()) {
            throw new IllegalArgumentException("a currency is an id such as coins");
        }
    }

    public boolean free() {
        return amount == 0L;
    }
}
