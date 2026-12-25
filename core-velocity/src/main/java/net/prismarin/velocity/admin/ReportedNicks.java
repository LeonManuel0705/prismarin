// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ReportedNicks {

    private final Map<UUID, String> nicks = new ConcurrentHashMap<>();

    void report(UUID player, String nick) {
        nicks.put(player, nick == null ? "" : nick);
    }

    void forget(UUID player) {
        nicks.remove(player);
    }

    Optional<String> nickOf(UUID player) {
        return Optional.ofNullable(nicks.get(player)).filter(nick -> !nick.isEmpty());
    }

    boolean withoutNick(UUID player) {
        return "".equals(nicks.get(player));
    }

    Optional<UUID> ownerOf(String nick) {
        return nick.isEmpty() ? Optional.empty() : nicks.entrySet().stream()
                .filter(entry -> entry.getValue().equalsIgnoreCase(nick))
                .map(Map.Entry::getKey)
                .findFirst();
    }
}
