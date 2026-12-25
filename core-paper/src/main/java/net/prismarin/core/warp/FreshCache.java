// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.warp;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

public final class FreshCache<T> {

    private final AtomicLong tickets = new AtomicLong();
    private final T empty;
    private long applied;
    private T value;

    public FreshCache(T empty) {
        this.empty = Objects.requireNonNull(empty, "empty");
        this.value = empty;
    }

    public long ticket() {
        return tickets.incrementAndGet();
    }

    public synchronized boolean offer(long ticket, T fresh) {
        if (fresh == null || ticket <= applied) {
            return false;
        }
        applied = ticket;
        value = fresh;
        return true;
    }

    public synchronized T get() {
        return value;
    }

    public synchronized void clear() {
        applied = tickets.get();
        value = empty;
    }
}
