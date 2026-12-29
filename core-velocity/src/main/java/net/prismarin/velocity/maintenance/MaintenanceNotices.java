// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import com.velocitypowered.api.proxy.ConsoleCommandSource;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.title.Title;
import net.prismarin.velocity.admin.AdminContext;
import net.prismarin.velocity.maintenance.MaintenanceTransition.Type;

final class MaintenanceNotices {

    static final String STAFF = "prismarin.admin.maintenance";
    private static final long ON_TIME_MILLIS = 1_500L;
    private static final long JUST_PLANNED_MILLIS = 2_000L;
    private static final long STARTED = 0L;
    private static final Title.Times ARRIVAL_TIMES = Title.Times.times(Duration.ofMillis(300L), Duration.ofSeconds(4L),
            Duration.ofMillis(500L));

    private final ProxyServer proxy;
    private final Supplier<MaintenanceBook> book;
    private final MaintenanceAccess access;
    private final MaintenanceTexts texts;
    private final MaintenanceEvictor evictor;
    private final MaintenanceAuthors authors;
    private final MaintenanceArrivals arrivals;
    private final Supplier<MaintenanceSettings> settings;
    private final Clock clock;
    private final Map<UUID, Map<String, Long>> heard = new ConcurrentHashMap<>();
    private final Map<UUID, BossBar> bars = new ConcurrentHashMap<>();
    private final Map<String, Long> graces = new ConcurrentHashMap<>();

    MaintenanceNotices(ProxyServer proxy, Supplier<MaintenanceBook> book, MaintenanceAccess access,
                       MaintenanceTexts texts, MaintenanceEvictor evictor, MaintenanceAuthors authors,
                       MaintenanceArrivals arrivals, Supplier<MaintenanceSettings> settings, Clock clock) {
        this.proxy = proxy;
        this.book = book;
        this.access = access;
        this.texts = texts;
        this.evictor = evictor;
        this.authors = authors;
        this.arrivals = arrivals;
        this.settings = settings;
        this.clock = clock;
    }

    synchronized void tick() {
        List<MaintenanceEntry> entries = List.copyOf(book.get().entries().values());
        if (entries.isEmpty() && heard.isEmpty() && bars.isEmpty()) {
            arrivals.clear();
            return;
        }
        long now = clock.millis();
        Set<UUID> online = new HashSet<>();
        for (Player player : proxy.getAllPlayers()) {
            online.add(player.getUniqueId());
            tick(player, entries, now);
        }
        heard.keySet().retainAll(online);
        bars.keySet().retainAll(online);
        arrivals.keep(online);
    }

    private void tick(Player player, List<MaintenanceEntry> entries, long now) {
        String server = server(player);
        MaintenanceArrivals.Stage arrival = arrivals.stage(player.getUniqueId());
        MaintenanceEntry nearest = null;
        long shortest = Long.MAX_VALUE;
        for (MaintenanceEntry entry : entries) {
            if (server == null || !access.covers(entry.target(), server)
                    || entry.active() && !evictor.knows(entry)) {
                continue;
            }
            long left = entry.active() ? evictor.deadline(entry) - now : entry.startAt() - now;
            if (left <= 0L) {
                continue;
            }
            if (entry.active()) {
                graces.put(entry.id(), evictor.deadline(entry));
                started(player, entry, server);
            } else {
                countdown(player, entry, left, arrival);
            }
            boolean counts = entry.active() ? !access.allowed(player, entry, server)
                    : left <= settings.get().bossBarSeconds() * 1_000L;
            if (counts && left < shortest) {
                nearest = entry;
                shortest = left;
            }
        }
        bar(player, nearest, shortest);
    }

    private void countdown(Player player, MaintenanceEntry entry, long left, MaintenanceArrivals.Stage arrival) {
        if (arrival == MaintenanceArrivals.Stage.LOADING) {
            return;
        }
        long step = Long.MAX_VALUE;
        for (long candidate : settings.get().countdown()) {
            if (candidate >= left) {
                step = Math.min(step, candidate);
            }
        }
        boolean arrived = left <= settings.get().joinNotice() && (arrival == MaintenanceArrivals.Stage.LOGGED_IN
                || arrival == MaintenanceArrivals.Stage.SWITCHED && !entry.target().isNetwork());
        if (step == Long.MAX_VALUE && !arrived || !hears(player, entry, step) && !arrived
                || justPlanned(player, entry)) {
            return;
        }
        long shown = step - left < ON_TIME_MILLIS ? step : left;
        if (arrived) {
            title(player, entry, shown);
        }
        player.sendMessage(texts.detailed(player, "maintenance.countdown", entry, false,
                texts.target(player, entry.target()), texts.afterIn(player, "left", shown)));
    }

    private void title(Player player, MaintenanceEntry entry, long left) {
        TagResolver target = texts.target(player, entry.target());
        TagResolver after = texts.afterIn(player, "left", left);
        Component title = texts.render(player, "maintenance.arrival-title", target, after);
        Component subtitle = texts.render(player, "maintenance.arrival-subtitle", target, after);
        if (!title.equals(Component.empty()) || !subtitle.equals(Component.empty())) {
            player.showTitle(Title.title(title, subtitle, ARRIVAL_TIMES));
        }
    }

    private boolean justPlanned(Player player, MaintenanceEntry entry) {
        return book.get().log().stream().map(MaintenanceBook.Change::transition)
                .anyMatch(change -> change.type() == Type.SCHEDULED && change.target().equals(entry.target())
                        && change.start() == entry.startAt() && clock.millis() - change.at() < JUST_PLANNED_MILLIS
                        && authors.wrote(player, change));
    }

    private void started(Player player, MaintenanceEntry entry, String server) {
        if (!hears(player, entry, STARTED)) {
            return;
        }
        String key = access.allowed(player, entry, server) ? "maintenance.started-access"
                : entry.target().isNetwork() || !evictor.hasLobby(player, server) ? "maintenance.started-leave"
                : "maintenance.started-lobby";
        texts.send(player, key, texts.target(player, entry.target()),
                texts.until(player, "left", evictor.deadline(entry)));
    }

    private boolean hears(Player player, MaintenanceEntry entry, long step) {
        Long last = heard.computeIfAbsent(player.getUniqueId(), id -> new ConcurrentHashMap<>())
                .put(entry.id(), step);
        return last == null || last != step;
    }

    private void bar(Player player, MaintenanceEntry entry, long left) {
        if (entry == null) {
            BossBar shown = bars.remove(player.getUniqueId());
            if (shown != null) {
                player.hideBossBar(shown);
            }
            return;
        }
        long whole = 1_000L * (entry.active() ? settings.get().graceSeconds() : settings.get().bossBarSeconds());
        float progress = Math.clamp((float) left / Math.max(1_000L, whole), 0.0F, 1.0F);
        BossBar.Color color = entry.active() ? BossBar.Color.RED : BossBar.Color.YELLOW;
        Component title = entry.active()
                ? texts.render(player, "maintenance.bar-grace", texts.target(player, entry.target()),
                        texts.length(player, "left", left))
                : texts.render(player, "maintenance.bar", texts.target(player, entry.target()),
                        texts.afterIn(player, "left", left));
        BossBar bar = bars.get(player.getUniqueId());
        if (bar == null) {
            bar = BossBar.bossBar(title, progress, color, BossBar.Overlay.PROGRESS);
            bars.put(player.getUniqueId(), bar);
            player.showBossBar(bar);
            return;
        }
        bar.name(title);
        bar.progress(progress);
        bar.color(color);
    }

    synchronized void adopted(MaintenanceBook before, MaintenanceBook after,
                              List<MaintenanceTransition> transitions) {
        for (MaintenanceTransition transition : transitions) {
            if (!transition.blockOnly() && (transition.type() == Type.STARTED || transition.type() == Type.ENDED)) {
                staff(transition);
            }
        }
        Map<String, MaintenanceEntry> gone = new HashMap<>();
        before.entries().values().stream().filter(entry -> entry.planned()
                || graces.getOrDefault(entry.id(), 0L) > clock.millis()).forEach(entry -> gone.put(entry.id(), entry));
        after.entries().values().forEach(entry -> gone.remove(entry.id()));
        graces.keySet().removeIf(id -> after.entries().values().stream().noneMatch(entry -> entry.id().equals(id)));
        if (gone.isEmpty()) {
            return;
        }
        for (Player player : proxy.getAllPlayers()) {
            Map<String, Long> known = heard.get(player.getUniqueId());
            for (MaintenanceEntry entry : gone.values()) {
                if (known != null && known.remove(entry.id()) != null && !closedBy(player, entry, transitions)) {
                    texts.send(player, "maintenance.called-off", texts.target(player, entry.target()));
                }
            }
        }
    }

    private boolean closedBy(Player player, MaintenanceEntry entry, List<MaintenanceTransition> transitions) {
        return transitions.stream().anyMatch(transition -> transition.target().equals(entry.target())
                && (transition.type() == Type.ENDED || transition.type() == Type.CANCELLED)
                && authors.wrote(player, transition));
    }

    private void staff(MaintenanceTransition transition) {
        String key = transition.type() == Type.STARTED ? "maintenance.staff-started" : "maintenance.staff-ended";
        for (Player player : proxy.getAllPlayers()) {
            if (player.hasPermission(STAFF) && !authors.wrote(player, transition)) {
                texts.send(player, key, texts.target(player, transition.target()),
                        Placeholder.unparsed("staff", transition.actor()));
            }
        }
        ConsoleCommandSource console = proxy.getConsoleCommandSource();
        if (transition.automatic() || !transition.actor().equals(AdminContext.actor(console))) {
            texts.send(console, key, texts.target(console, transition.target()),
                    Placeholder.unparsed("staff", transition.actor()));
        }
    }

    synchronized void stop() {
        for (Player player : proxy.getAllPlayers()) {
            bar(player, null, 0L);
        }
        heard.clear();
        arrivals.clear();
    }

    static String server(Player player) {
        return player.getCurrentServer().map(connection -> connection.getServerInfo().getName()).orElse(null);
    }
}
