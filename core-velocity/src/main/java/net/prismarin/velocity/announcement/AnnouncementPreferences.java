// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.announcement;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import net.prismarin.api.announcement.AnnouncementService;
import net.prismarin.api.announcement.AnnouncementVisibilityChangedEvent;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.profile.PlayerProfile;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.profile.ProfileSettingChangedEvent;
import org.slf4j.Logger;

public final class AnnouncementPreferences {

    public interface Relay {

        void send(UUID player, ProfileSettingChangedEvent change);
    }

    private final ProfileService profiles;
    private final EventBus events;
    private final String defaultLocale;
    private final Function<UUID, Optional<String>> names;
    private final Relay relay;
    private final Executor executor;
    private final Logger logger;
    private final Map<UUID, CompletableFuture<Boolean>> states = new ConcurrentHashMap<>();
    private final Map<UUID, CompletableFuture<Void>> stores = new ConcurrentHashMap<>();
    private final Set<UUID> changed = ConcurrentHashMap.newKeySet();

    public AnnouncementPreferences(ProfileService profiles, EventBus events, String defaultLocale,
                                   Function<UUID, Optional<String>> names, Relay relay, Executor executor,
                                   Logger logger) {
        this.profiles = profiles;
        this.events = events;
        this.defaultLocale = defaultLocale;
        this.names = names;
        this.relay = relay;
        this.executor = executor;
        this.logger = logger;
    }

    public static boolean hidden(PlayerProfile profile) {
        return Boolean.parseBoolean(profile.getSettings().get(AnnouncementService.SETTING_HIDDEN));
    }

    public static ProfileSettingChangedEvent change(UUID player, boolean hidden) {
        return new ProfileSettingChangedEvent(player, AnnouncementService.SETTING_HIDDEN,
                hidden ? Boolean.TRUE.toString() : "");
    }

    public void joined(UUID player) {
        states.put(player, profiles.find(player)
                .thenApply(found -> found.map(AnnouncementPreferences::hidden).orElse(false))
                .exceptionally(error -> {
                    logger.debug("Could not read whether {} hides announcements", player, error);
                    return false;
                }));
    }

    public void left(UUID player) {
        states.remove(player);
        changed.remove(player);
    }

    public boolean hides(UUID player) {
        CompletableFuture<Boolean> state = states.get(player);
        return state != null && state.getNow(false);
    }

    public CompletableFuture<Boolean> hidden(UUID player) {
        Objects.requireNonNull(player, "player");
        CompletableFuture<Boolean> state = states.get(player);
        if (state != null) {
            return state.copy();
        }
        return profiles.find(player).thenApply(found -> found.map(AnnouncementPreferences::hidden).orElse(false));
    }

    public CompletableFuture<Boolean> setHidden(UUID player, boolean hidden) {
        Objects.requireNonNull(player, "player");
        ProfileSettingChangedEvent change = change(player, hidden);
        AtomicBoolean before = new AtomicBoolean();
        boolean online;
        CompletableFuture<Boolean> stored;
        synchronized (this) {
            online = states.computeIfPresent(player, (key, state) -> {
                before.set(state.getNow(false));
                return CompletableFuture.completedFuture(hidden);
            }) != null;
            stored = queued(player, change);
            if (online) {
                changed.add(player);
                tellServer(player, change);
            }
        }
        if (!online) {
            return stored.thenApplyAsync(differs -> {
                if (differs) {
                    publish(player, hidden, change);
                }
                return differs;
            }, executor);
        }
        boolean differs = before.get() != hidden;
        if (differs) {
            publish(player, hidden, change);
        }
        return stored.thenApply(unused -> differs);
    }

    public void resync(UUID player) {
        synchronized (this) {
            if (changed.contains(player)) {
                tellServer(player, change(player, hides(player)));
            }
        }
    }

    private void tellServer(UUID player, ProfileSettingChangedEvent change) {
        try {
            relay.send(player, change);
        } catch (RuntimeException e) {
            logger.debug("Could not tell the server of {} about the announcement choice", player, e);
        }
    }

    private void publish(UUID player, boolean hidden, ProfileSettingChangedEvent change) {
        events.publish(new AnnouncementVisibilityChangedEvent(player, hidden));
        events.publish(change);
    }

    private CompletableFuture<Boolean> queued(UUID player, ProfileSettingChangedEvent change) {
        CompletableFuture<Void> done = new CompletableFuture<>();
        CompletableFuture<Void> previous = stores.put(player, done);
        return (previous == null ? CompletableFuture.<Void>completedFuture(null) : previous)
                .thenCompose(unused -> store(player, change))
                .whenComplete((differs, error) -> {
                    stores.remove(player, done);
                    done.complete(null);
                });
    }

    private CompletableFuture<Boolean> store(UUID player, ProfileSettingChangedEvent change) {
        return apply(player, change).exceptionallyCompose(error -> {
            Throwable cause = cause(error);
            if (!(cause instanceof IllegalStateException)) {
                return CompletableFuture.failedFuture(cause);
            }
            return profiles.find(player).thenCompose(found -> found.isPresent() ? apply(player, change)
                    : create(player, change, cause));
        });
    }

    private CompletableFuture<Boolean> apply(UUID player, ProfileSettingChangedEvent change) {
        boolean hidden = !change.removed();
        AtomicBoolean before = new AtomicBoolean();
        return profiles.modify(player, profile -> {
            before.set(hidden(profile));
            change.applyTo(profile.getSettings());
        }).thenApply(profile -> before.get() != hidden);
    }

    private CompletableFuture<Boolean> create(UUID player, ProfileSettingChangedEvent change, Throwable cause) {
        Optional<String> name = names.apply(player);
        if (name.isEmpty()) {
            return CompletableFuture.failedFuture(cause);
        }
        PlayerProfile created = PlayerProfile.create(player, name.get(), defaultLocale);
        change.applyTo(created.getSettings());
        return profiles.save(created).thenApply(unused -> !change.removed());
    }

    private static Throwable cause(Throwable error) {
        return error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
    }
}
