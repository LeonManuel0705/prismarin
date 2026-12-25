// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import java.util.Map;

record PerEvent<T>(T common, Map<DiscordEvent, T> single) {

    PerEvent {
        single = Map.copyOf(single);
    }

    static <T> PerEvent<T> always(T common) {
        return new PerEvent<>(common, Map.of());
    }

    T of(DiscordEvent event) {
        return single.getOrDefault(event, common);
    }
}
