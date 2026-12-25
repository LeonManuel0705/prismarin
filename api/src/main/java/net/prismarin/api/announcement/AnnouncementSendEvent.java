// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.announcement;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import net.prismarin.api.event.Cancellable;
import net.prismarin.api.event.PrismarinEvent;

public final class AnnouncementSendEvent implements PrismarinEvent, Cancellable {

    public static final Pattern PLACEHOLDER = Pattern.compile("[a-z0-9_]{1,32}");

    private final Announcement announcement;
    private final AnnouncementTrigger trigger;
    private final Set<UUID> recipients;
    private final Map<String, String> placeholders;
    private volatile boolean cancelled;

    public AnnouncementSendEvent(Announcement announcement, AnnouncementTrigger trigger, Collection<UUID> recipients) {
        this.announcement = Objects.requireNonNull(announcement, "announcement");
        this.trigger = Objects.requireNonNull(trigger, "trigger");
        this.recipients = Collections.synchronizedSet(new LinkedHashSet<>(Objects.requireNonNull(recipients,
                "recipients")));
        this.placeholders = Collections.synchronizedMap(new LinkedHashMap<>());
    }

    public Announcement announcement() {
        return announcement;
    }

    public AnnouncementTrigger trigger() {
        return trigger;
    }

    public Set<UUID> recipients() {
        return recipients;
    }

    public Map<String, String> placeholders() {
        return placeholders;
    }

    public void placeholder(String key, String value) {
        if (key == null || !PLACEHOLDER.matcher(key).matches()) {
            throw new IllegalArgumentException("placeholder '" + key + "' must match " + PLACEHOLDER.pattern());
        }
        placeholders.put(key, Objects.requireNonNull(value, "value"));
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }
}
