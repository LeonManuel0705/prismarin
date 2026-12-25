// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.gui;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class PromptAnswers<Q> {

    static final long ECHO_MILLIS = 2_000L;

    enum Source {
        LEGACY,
        MODERN
    }

    private record Taken(Source source, long at) {
    }

    private final Map<UUID, Q> open = new ConcurrentHashMap<>();
    private final Map<UUID, Taken> taken = new ConcurrentHashMap<>();

    Optional<Q> ask(UUID player, Q question) {
        taken.remove(player);
        return Optional.ofNullable(open.put(player, question));
    }

    boolean waiting(UUID player) {
        return open.containsKey(player);
    }

    boolean expire(UUID player, Q question) {
        return open.remove(player, question);
    }

    Optional<Q> drop(UUID player) {
        taken.remove(player);
        return Optional.ofNullable(open.remove(player));
    }

    Set<UUID> players() {
        return Set.copyOf(open.keySet());
    }

    Optional<Q> claim(UUID player, Source source, long now) {
        Q question = open.remove(player);
        if (question == null) {
            return Optional.empty();
        }
        taken.put(player, new Taken(source, now));
        return Optional.of(question);
    }

    boolean echo(UUID player, Source source, long now) {
        Taken last = taken.get(player);
        if (last == null) {
            return false;
        }
        if (now - last.at() > ECHO_MILLIS) {
            taken.remove(player, last);
            return false;
        }
        return last.source() != source && taken.remove(player, last);
    }
}
