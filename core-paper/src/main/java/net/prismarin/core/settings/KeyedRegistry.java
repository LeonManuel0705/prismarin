// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.settings;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import net.prismarin.api.event.Subscription;

public final class KeyedRegistry<T> {

    private record Entry<T>(T value, String key, int order, long sequence) {
    }

    private final String kind;
    private final Function<? super T, String> keys;
    private final ToIntFunction<? super T> orders;
    private final AtomicLong sequence = new AtomicLong();
    private volatile List<Entry<T>> entries = List.of();

    public KeyedRegistry(String kind, Function<? super T, String> keys, ToIntFunction<? super T> orders) {
        this.kind = Objects.requireNonNull(kind, "kind");
        this.keys = Objects.requireNonNull(keys, "keys");
        this.orders = Objects.requireNonNull(orders, "orders");
    }

    public Subscription register(T value) {
        Objects.requireNonNull(value, kind);
        String key = Objects.requireNonNull(keys.apply(value), kind + " key");
        Entry<T> entry = new Entry<>(value, key, orders.applyAsInt(value), sequence.getAndIncrement());
        synchronized (this) {
            if (get(key).isPresent()) {
                throw new IllegalArgumentException(kind + " '" + key + "' is already registered");
            }
            List<Entry<T>> updated = new ArrayList<>(entries);
            updated.add(entry);
            updated.sort(Comparator.comparingInt((Entry<T> item) -> item.order()).thenComparingLong(Entry::sequence));
            entries = List.copyOf(updated);
        }
        return () -> remove(entry);
    }

    public Optional<T> get(String key) {
        if (key == null) {
            return Optional.empty();
        }
        for (Entry<T> entry : entries) {
            if (entry.key().equals(key)) {
                return Optional.of(entry.value());
            }
        }
        return Optional.empty();
    }

    public List<T> values() {
        return entries.stream().map(Entry::value).toList();
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    private synchronized void remove(Entry<T> entry) {
        List<Entry<T>> updated = new ArrayList<>(entries);
        if (updated.remove(entry)) {
            entries = List.copyOf(updated);
        }
    }
}
