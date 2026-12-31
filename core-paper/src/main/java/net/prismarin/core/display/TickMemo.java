// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.display;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.IntSupplier;

public final class TickMemo<K, V> {

    private final IntSupplier clock;
    private final Map<K, V> values = new HashMap<>();
    private int tick;

    public TickMemo(IntSupplier clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public V get(K key, Function<? super K, ? extends V> loader) {
        int now = clock.getAsInt();
        if (now != tick) {
            values.clear();
            tick = now;
        }
        return values.computeIfAbsent(key, loader);
    }
}
