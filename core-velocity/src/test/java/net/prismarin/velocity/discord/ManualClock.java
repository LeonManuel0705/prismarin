// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

final class ManualClock extends Clock {

    static final Instant START = Instant.parse("2026-12-21T17:00:00Z");

    private final List<Duration> pauses = new CopyOnWriteArrayList<>();
    private volatile Instant now = START;

    void advance(Duration duration) {
        now = now.plus(duration);
    }

    void pause(Duration duration) {
        pauses.add(duration);
        advance(duration);
    }

    List<Duration> pauses() {
        return List.copyOf(pauses);
    }

    @Override
    public Instant instant() {
        return now;
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }
}
