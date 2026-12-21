package net.prismarin.velocity.maintenance;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

final class TestClock extends Clock {

    static final long START = Instant.parse("2026-12-21T12:00:00Z").toEpochMilli();

    private final Clock base;
    private long offset;

    TestClock() {
        this.base = null;
        this.offset = START;
    }

    TestClock(Clock base, Duration skew) {
        this.base = base;
        this.offset = skew.toMillis();
    }

    void advance(Duration by) {
        offset += by.toMillis();
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }

    @Override
    public Instant instant() {
        return Instant.ofEpochMilli(millis());
    }

    @Override
    public long millis() {
        return (base == null ? 0L : base.millis()) + offset;
    }
}
