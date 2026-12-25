// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import java.util.List;
import java.util.Optional;
import java.util.Set;

record DiscordEntry(String id, boolean enabled, String webhook, Set<DiscordEvent> events, DiscordTargets targets,
                    Ping ping, PerEvent<String> text, Optional<DiscordEmbed> embed, String username, String avatar) {

    record Ping(List<String> roles, List<String> users, boolean everyone) {

        Ping {
            roles = List.copyOf(roles);
            users = List.copyOf(users);
        }
    }

    DiscordEntry {
        events = Set.copyOf(events);
    }

    boolean wants(DiscordEvent event, DiscordTargets.Place place) {
        return enabled && events.contains(event) && targets.allows(place);
    }

    boolean watches(Set<DiscordEvent> group, DiscordTargets.Place place) {
        return enabled && targets.allows(place) && group.stream().anyMatch(events::contains);
    }
}
