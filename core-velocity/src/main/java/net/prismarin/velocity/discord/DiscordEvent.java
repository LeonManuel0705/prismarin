// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

public enum DiscordEvent {
    MAINTENANCE_SCHEDULED("maintenance.scheduled", DiscordPlaceholders.MAINTENANCE),
    MAINTENANCE_STARTED("maintenance.started", DiscordPlaceholders.MAINTENANCE),
    MAINTENANCE_EXTENDED("maintenance.extended", DiscordPlaceholders.MAINTENANCE),
    MAINTENANCE_ENDED("maintenance.ended", DiscordPlaceholders.MAINTENANCE),
    MAINTENANCE_CANCELLED("maintenance.cancelled", DiscordPlaceholders.MAINTENANCE),
    SERVER_DOWN("server.down", DiscordPlaceholders.SERVER),
    SERVER_UP("server.up", DiscordPlaceholders.SERVER),
    SERVER_LAG("server.lag", DiscordPlaceholders.LAG),
    REPORT_CREATED("report.created", DiscordPlaceholders.REPORT);

    private final String id;
    private final Set<String> placeholders;

    DiscordEvent(String id, Set<String> placeholders) {
        this.id = id;
        this.placeholders = placeholders;
    }

    public String id() {
        return id;
    }

    public Set<String> placeholders() {
        return placeholders;
    }

    public static Optional<DiscordEvent> byId(String id) {
        String wanted = id == null ? "" : id.strip();
        return Arrays.stream(values()).filter(event -> event.id.equalsIgnoreCase(wanted)).findFirst();
    }

    static List<String> ids() {
        return Arrays.stream(values()).map(DiscordEvent::id).toList();
    }

    static boolean known(String placeholder) {
        return Arrays.stream(values()).anyMatch(event -> event.placeholders.contains(placeholder));
    }

    static Set<String> placeholders(Set<DiscordEvent> events) {
        return events.stream().flatMap(event -> event.placeholders.stream()).collect(Collectors.toUnmodifiableSet());
    }
}
