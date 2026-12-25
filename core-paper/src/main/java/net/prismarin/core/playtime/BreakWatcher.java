// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.playtime.PlaytimeBreakEvent;
import net.prismarin.api.playtime.PlaytimeKickEvent;
import net.prismarin.api.playtime.PlaytimeSession;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.server.GameState;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.core.moderation.ModerationChannel;
import net.prismarin.core.network.ArrivalTracker;
import net.prismarin.shared.status.SimpleGameStateService;
import net.prismarin.shared.text.Numbers;
import org.bukkit.entity.Player;

@Singleton
public final class BreakWatcher {

    public static final String KICK_TYPE = "playtime-kick";

    private static final long FALLBACK_KICK_TICKS = 40L;
    private static final long MIN_WAIT_SECONDS = 60L;

    private static final class State {

        private volatile boolean loaded;
        private boolean first = true;
        private boolean kicked;
        private long joinedAt;
        private long streak;
        private long notified;
        private long previousActive;
        private String warned = "";
        private String kickedFor = "";
        private long graceUntil;
        private boolean roundNotice;
    }

    private final PrismarinCorePlugin plugin;
    private final LocaleService locale;
    private final ProfileService profiles;
    private final EventBus events;
    private final SimpleGameStateService gameState;
    private final ArrivalTracker arrivals;
    private final Map<UUID, State> states = new ConcurrentHashMap<>();
    private volatile PaperPlaytime owner;
    private volatile boolean warnedProxy;

    @Inject
    public BreakWatcher(PrismarinCorePlugin plugin, LocaleService locale, ProfileService profiles, EventBus events,
                        SimpleGameStateService gameState, ArrivalTracker arrivals) {
        this.plugin = plugin;
        this.locale = locale;
        this.profiles = profiles;
        this.events = events;
        this.gameState = gameState;
        this.arrivals = arrivals;
    }

    void attach(PaperPlaytime playtime) {
        owner = playtime;
    }

    void detach() {
        owner = null;
        states.clear();
    }

    void joined(UUID player) {
        State state = new State();
        state.joinedAt = System.currentTimeMillis();
        states.put(player, state);
    }

    void left(UUID player) {
        states.remove(player);
    }

    void loaded(UUID player, PlaytimeDays.Day day) {
        State state = states.get(player);
        PaperPlaytime playtime = owner;
        ActivityTracker tracker = playtime == null ? null : playtime.tracker();
        if (state == null || tracker == null || !tracker.tracked(player)) {
            return;
        }
        if (tracker.continueStreak(player, day.streak(), day.active())) {
            state.previousActive = day.active();
            state.notified = day.streak() == tracker.streak(player) ? day.notified() : 0L;
        }
        state.streak = tracker.streak(player);
        state.warned = day.warned();
        state.kickedFor = day.kicked();
        state.loaded = true;
        Player online = plugin.getServer().getPlayer(player);
        if (online != null && online.isOnline()) {
            check(online, state);
        }
    }

    void check() {
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            State state = states.get(player.getUniqueId());
            if (state != null && state.loaded) {
                check(player, state);
            }
        }
    }

    private void check(Player player, State state) {
        PaperPlaytime playtime = owner;
        ActivityTracker tracker = playtime == null ? null : playtime.tracker();
        if (tracker == null || state.kicked) {
            return;
        }
        UUID uuid = player.getUniqueId();
        Optional<PlaytimeSession> found = tracker.session(uuid);
        if (found.isEmpty()) {
            return;
        }
        PlaytimeSession session = found.get();
        long now = System.currentTimeMillis();
        if (session.streakStartedAt() != state.streak) {
            state.streak = session.streakStartedAt();
            state.notified = 0L;
            state.roundNotice = false;
            state.graceUntil = 0L;
        }
        boolean first = state.first;
        state.first = false;
        if (kick(playtime, player, session, state, first, now)) {
            return;
        }
        tracker.unmask(uuid);
        if (!session.afk() && playtime.breakReminders(uuid)) {
            remind(playtime, player, session, state, now);
        }
    }

    private boolean kick(PaperPlaytime playtime, Player player, PlaytimeSession session, State state, boolean first,
                         long now) {
        UUID uuid = player.getUniqueId();
        OptionalInt limit = playtime.kickAfter(uuid);
        if (limit.isEmpty()) {
            return false;
        }
        PlaytimeSettings.AutoKick settings = playtime.settings().kick();
        boolean streak = settings.counts() == PlaytimeSettings.Basis.STREAK;
        if (streak && session.afk() && !first) {
            return false;
        }
        long played = streak ? session.streakSeconds(now) : playtime.todaySeconds(uuid);
        String key = streak ? "streak:" + state.streak : "day:" + playtime.today();
        long limitMinutes = limit.getAsInt();
        Locale language = PlayerLocales.of(player, profiles);
        BreakSchedule.Kick decision = BreakSchedule.kick(played, limitMinutes, settings.warningMinutes(),
                key.equals(state.warned), state.graceUntil, now, first, key.equals(state.kickedFor));
        switch (decision) {
            case NONE -> {
                return false;
            }
            case WARN, LATE_WARN -> {
                warn(playtime, uuid, state, key);
                long left = decision == BreakSchedule.Kick.LATE_WARN ? 1L
                        : Math.max(1L, (limitMinutes * 60L - played + 59L) / 60L);
                if (decision == BreakSchedule.Kick.LATE_WARN) {
                    state.graceUntil = now + BreakSchedule.LATE_GRACE_MILLIS;
                }
                player.sendMessage(locale.render("playtime.kick.warning", language,
                        Placeholder.unparsed("minutes", Numbers.format(left, language)),
                        duration("limit", limitMinutes * 60L, language)));
                return false;
            }
            default -> {
                return send(playtime, player, state, decision == BreakSchedule.Kick.REJOIN, now, streak, played,
                        limitMinutes, key, language);
            }
        }
    }

    private void warn(PaperPlaytime playtime, UUID player, State state, String key) {
        state.warned = key;
        store(playtime, player, book -> book.warned(player, key));
    }

    private boolean send(PaperPlaytime playtime, Player player, State state, boolean rejoin, long now, boolean streak,
                         long played, long limitMinutes, String key, Locale language) {
        UUID uuid = player.getUniqueId();
        if (playtime.settings().kick().waitForRound() && gameState.state() == GameState.RUNNING) {
            if (!state.roundNotice) {
                state.roundNotice = true;
                player.sendMessage(locale.render("playtime.kick.after-round", language,
                        duration("limit", limitMinutes * 60L, language)));
            }
            return false;
        }
        PlaytimeKickEvent.Moment moment = rejoin ? PlaytimeKickEvent.Moment.REJOIN : PlaytimeKickEvent.Moment.LIMIT;
        PlaytimeKickEvent event = new PlaytimeKickEvent(uuid, limitMinutes, played, moment);
        events.publish(event);
        if (event.isCancelled()) {
            return false;
        }
        long wait = waitSeconds(playtime, state, now, streak, rejoin);
        Component reason = locale.render(rejoin ? "playtime.kick.again" : "playtime.kick.screen", language,
                duration("time", wait, language), duration("played", played, language),
                duration("limit", limitMinutes * 60L, language));
        state.kicked = true;
        if (!rejoin) {
            playtime.tracker().unmask(uuid);
            state.kickedFor = key;
            store(playtime, uuid, book -> book.kicked(uuid, key));
        }
        disconnect(player, reason);
        return true;
    }

    private long waitSeconds(PaperPlaytime playtime, State state, long now, boolean streak, boolean rejoin) {
        long millis;
        if (streak) {
            long pause = playtime.settings().breaks().pauseMillis();
            long gone = rejoin && state.previousActive > 0L ? Math.max(0L, state.joinedAt - state.previousActive) : 0L;
            millis = pause - gone;
        } else {
            millis = playtime.dayClock().nextReset(Instant.ofEpochMilli(now)).toEpochMilli() - now;
        }
        return Math.max(MIN_WAIT_SECONDS, millis / 1_000L);
    }

    private void remind(PaperPlaytime playtime, Player player, PlaytimeSession session, State state, long now) {
        PlaytimeSettings.Breaks breaks = playtime.settings().breaks();
        long seconds = session.streakSeconds(now);
        OptionalLong due = BreakSchedule.due(breaks, seconds / 60L, state.notified);
        if (due.isEmpty()) {
            return;
        }
        long minutes = due.getAsLong();
        UUID uuid = player.getUniqueId();
        state.notified = minutes;
        long streak = state.streak;
        store(playtime, uuid, book -> book.notified(uuid, streak, minutes));
        PlaytimeBreakEvent event = new PlaytimeBreakEvent(uuid, minutes, seconds,
                BreakSchedule.message(breaks, minutes));
        events.publish(event);
        if (event.isCancelled()) {
            return;
        }
        Locale language = PlayerLocales.of(player, profiles);
        player.sendMessage(locale.render(event.message(), language, duration("time", seconds, language),
                duration("pause", breaks.pauseMinutes() * 60L, language)));
    }

    private void store(PaperPlaytime playtime, UUID player, Consumer<PlaytimeDays> write) {
        PlaytimeDays book = playtime.ledgerDays();
        if (book == null) {
            return;
        }
        CompletableFuture.runAsync(() -> write.accept(book), playtime.executor()).exceptionally(error -> {
            playtime.problem("Could not store the break state of " + player, error);
            return null;
        });
    }

    private void disconnect(Player player, Component reason) {
        JsonObject message = new JsonObject();
        message.addProperty("type", KICK_TYPE);
        message.addProperty("uuid", player.getUniqueId().toString());
        message.addProperty("reason", GsonComponentSerializer.gson().serialize(reason));
        player.sendPluginMessage(plugin, ModerationChannel.ID, message.toString().getBytes(StandardCharsets.UTF_8));
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (!arrivals.throughProxy(player.getUniqueId()) && plugin.getServer().getOnlineMode()) {
                player.kick(reason);
            } else if (!warnedProxy) {
                warnedProxy = true;
                plugin.getLogger().warning("The auto-kick of playtime.yml could not take " + player.getName()
                        + " off the network. It needs the PRISMARIN proxy plugin in the same version on the proxy.");
            }
        }, FALLBACK_KICK_TICKS);
    }

    private TagResolver duration(String name, long seconds, Locale language) {
        return Placeholder.component(name, PlaytimeDuration.render(locale, seconds, language));
    }
}
