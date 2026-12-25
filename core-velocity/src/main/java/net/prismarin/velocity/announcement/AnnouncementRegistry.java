// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.announcement;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import net.prismarin.api.announcement.Announcement;
import net.prismarin.api.event.Subscription;

public final class AnnouncementRegistry {

    private final Map<String, Announcement> plugins = new LinkedHashMap<>();
    private List<Announcement> configured = List.of();

    public synchronized void configure(List<Announcement> announcements) {
        configured = List.copyOf(announcements);
    }

    public synchronized Subscription register(Announcement announcement) {
        Objects.requireNonNull(announcement, "announcement");
        if (configuredIds().contains(announcement.id())) {
            throw new IllegalArgumentException(AnnouncementSettings.FILE_NAME + " already has the announcement '"
                    + announcement.id() + "'");
        }
        plugins.put(announcement.id(), announcement);
        return () -> unregister(announcement);
    }

    public synchronized List<Announcement> all() {
        Set<String> ids = configuredIds();
        List<Announcement> all = new ArrayList<>(configured);
        for (Announcement announcement : plugins.values()) {
            if (!ids.contains(announcement.id())) {
                all.add(announcement);
            }
        }
        return List.copyOf(all);
    }

    public List<Announcement> enabled() {
        return all().stream().filter(Announcement::enabled).toList();
    }

    public Optional<Announcement> find(String id) {
        String wanted = id == null ? "" : id.strip().toLowerCase(Locale.ROOT);
        return all().stream().filter(announcement -> announcement.id().equals(wanted)).findFirst();
    }

    public synchronized boolean fromPlugin(String id) {
        return plugins.containsKey(id) && !configuredIds().contains(id);
    }

    private synchronized void unregister(Announcement announcement) {
        if (plugins.get(announcement.id()) == announcement) {
            plugins.remove(announcement.id());
        }
    }

    private Set<String> configuredIds() {
        return configured.stream().map(Announcement::id).collect(Collectors.toSet());
    }
}
