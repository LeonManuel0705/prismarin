// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import java.util.Objects;
import java.util.OptionalLong;

public record ParkourResult(long time, OptionalLong previousBest, OptionalLong previousRecord,
                            boolean firstCompletion) {

    public ParkourResult {
        if (time < 1L) {
            throw new IllegalArgumentException("a parkour time is at least 1 ms");
        }
        previousBest = Objects.requireNonNullElse(previousBest, OptionalLong.empty());
        previousRecord = Objects.requireNonNullElse(previousRecord, OptionalLong.empty());
    }

    public static ParkourResult of(long time, long storedBefore, long completionsBefore, OptionalLong record) {
        OptionalLong best = storedBefore > 0L ? OptionalLong.of(storedBefore) : OptionalLong.empty();
        return new ParkourResult(time, best, record, completionsBefore <= 0L && best.isEmpty());
    }

    public boolean personalBest() {
        return previousBest.isEmpty() || time < previousBest.getAsLong();
    }

    public boolean courseRecord() {
        return previousRecord.isEmpty() || time < previousRecord.getAsLong();
    }

    public long best() {
        return personalBest() ? time : previousBest.getAsLong();
    }

    public long difference() {
        if (previousBest.isEmpty()) {
            return 0L;
        }
        return Math.abs(time - previousBest.getAsLong());
    }
}
