// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.warp;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class DeleteConfirmations {

    public static final Duration VALID = Duration.ofSeconds(60);
    public static final String FLAG = "--confirm";

    private final Clock clock;
    private final Map<UUID, Question> open = new ConcurrentHashMap<>();

    private record Question(String warp, Instant until) {
    }

    public DeleteConfirmations(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public void ask(UUID player, String warp) {
        open.put(player, new Question(warp, clock.instant().plus(VALID)));
    }

    public boolean confirm(UUID player, String warp) {
        Question question = open.get(player);
        if (question == null || !question.warp().equals(warp)) {
            return false;
        }
        open.remove(player, question);
        return !clock.instant().isAfter(question.until());
    }

    public void forget(UUID player) {
        open.remove(player);
    }

    public void clear() {
        open.clear();
    }
}
