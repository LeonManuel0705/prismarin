// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.stats.LeaderboardEntry;
import net.prismarin.core.locale.ConfiguredText;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.lobby.LobbyPlugin;
import net.prismarin.lobby.leaderboard.LeaderboardsFile;
import net.prismarin.shared.config.CoreConfig;
import org.bukkit.Chunk;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.ChunkLoadEvent;

@Singleton
public final class ParkourHolograms implements Listener {

    private static final int LINE_WIDTH = 250;

    private final LobbyPlugin plugin;
    private final LocaleService locale;
    private final ProfileService profiles;
    private final ConfiguredText texts;
    private final CoreConfig config;
    private final Map<String, Map<String, TextDisplay>> entities = new HashMap<>();
    private final Map<UUID, String> viewers = new HashMap<>();
    private Map<String, ParkourCourse> shown = Map.of();
    private ParkourSettings.Hologram style = ParkourSettings.Hologram.DEFAULT;
    private Function<String, Optional<LeaderboardEntry>> records = course -> Optional.empty();

    @Inject
    public ParkourHolograms(LobbyPlugin plugin, LocaleService locale, ProfileService profiles, ConfiguredText texts,
                            CoreConfig config) {
        this.plugin = plugin;
        this.locale = locale;
        this.profiles = profiles;
        this.texts = texts;
        this.config = config;
    }

    public void start(Function<String, Optional<LeaderboardEntry>> source) {
        records = source;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getServer().getOnlinePlayers().forEach(this::assign);
    }

    public void stop() {
        HandlerList.unregisterAll(this);
        entities.values().forEach(byLanguage -> byLanguage.values().forEach(TextDisplay::remove));
        entities.clear();
        viewers.clear();
        shown = Map.of();
    }

    public void show(List<ParkourCourse> courses, ParkourSettings.Hologram hologram) {
        Map<String, ParkourCourse> wanted = new LinkedHashMap<>();
        courses.stream().filter(course -> course.hologram() && course.start().isPresent())
                .forEach(course -> wanted.put(course.id(), course));
        boolean restyled = !hologram.equals(style);
        style = hologram;
        for (String id : List.copyOf(entities.keySet())) {
            ParkourCourse after = wanted.get(id);
            if (restyled || after == null || !after.equals(shown.get(id))) {
                despawn(id);
            }
        }
        shown = Map.copyOf(wanted);
        shown.values().forEach(this::spawn);
    }

    public void refresh(String id) {
        ParkourCourse course = shown.get(id);
        if (course == null) {
            return;
        }
        entities.getOrDefault(id, Map.of()).forEach((language, display) -> {
            if (display.isValid()) {
                display.text(text(course, language));
            }
        });
    }

    public void refreshAll() {
        plugin.getServer().getOnlinePlayers().forEach(this::assign);
        Set<String> languages = new HashSet<>(viewers.values());
        for (ParkourCourse course : shown.values()) {
            Map<String, TextDisplay> byLanguage = entities.getOrDefault(course.id(), Map.of());
            List.copyOf(byLanguage.keySet()).stream()
                    .filter(language -> !languages.contains(language) || !byLanguage.get(language).isValid())
                    .forEach(language -> despawn(course.id(), language));
            spawn(course);
            refresh(course.id());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                assign(player);
                shown.values().forEach(this::spawn);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        viewers.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        Chunk chunk = event.getChunk();
        List<ParkourCourse> inside = shown.values().stream()
                .filter(course -> course.world().equals(chunk.getWorld().getName()))
                .filter(course -> course.start().filter(start -> start.x() >> 4 == chunk.getX()
                        && start.z() >> 4 == chunk.getZ()).isPresent())
                .toList();
        if (!inside.isEmpty()) {
            plugin.getServer().getScheduler().runTask(plugin, () -> inside.forEach(this::spawn));
        }
    }

    private void assign(Player player) {
        String language = language(player);
        String previous = viewers.put(player.getUniqueId(), language);
        if (language.equals(previous)) {
            return;
        }
        for (Map<String, TextDisplay> byLanguage : entities.values()) {
            if (previous != null && byLanguage.containsKey(previous)) {
                player.hideEntity(plugin, byLanguage.get(previous));
            }
            TextDisplay display = byLanguage.get(language);
            if (display != null && display.isValid()) {
                player.showEntity(plugin, display);
            }
        }
    }

    private void spawn(ParkourCourse course) {
        World world = plugin.getServer().getWorld(course.world());
        ParkourPoint start = course.start().orElse(null);
        if (world == null || start == null || !world.isChunkLoaded(start.x() >> 4, start.z() >> 4)) {
            return;
        }
        Map<String, TextDisplay> byLanguage = entities.computeIfAbsent(course.id(), id -> new HashMap<>());
        for (String language : new HashSet<>(viewers.values())) {
            TextDisplay existing = byLanguage.get(language);
            if (existing != null && existing.isValid()) {
                continue;
            }
            Location location = new Location(world, start.x() + 0.5, start.y() + style.height(), start.z() + 0.5);
            TextDisplay display = world.spawn(location, TextDisplay.class, entity -> {
                entity.setPersistent(false);
                entity.setVisibleByDefault(false);
                style(entity);
                entity.text(text(course, language));
            });
            byLanguage.put(language, display);
            viewers.forEach((uuid, chosen) -> {
                Player viewer = plugin.getServer().getPlayer(uuid);
                if (viewer != null && chosen.equals(language)) {
                    viewer.showEntity(plugin, display);
                }
            });
        }
    }

    private void despawn(String id) {
        Map<String, TextDisplay> byLanguage = entities.remove(id);
        if (byLanguage != null) {
            byLanguage.values().forEach(TextDisplay::remove);
        }
    }

    private void despawn(String id, String language) {
        Map<String, TextDisplay> byLanguage = entities.get(id);
        TextDisplay display = byLanguage == null ? null : byLanguage.remove(language);
        if (display != null) {
            display.remove();
        }
    }

    private void style(TextDisplay entity) {
        entity.setBillboard(Display.Billboard.CENTER);
        entity.setAlignment(TextDisplay.TextAlignment.CENTER);
        entity.setShadowed(true);
        entity.setSeeThrough(false);
        entity.setLineWidth(LINE_WIDTH);
        Optional<Integer> argb = new LeaderboardsFile.Display("center", style.background(), true, LINE_WIDTH, 1.0)
                .argb();
        if (argb.isPresent()) {
            entity.setDefaultBackground(false);
            entity.setBackgroundColor(Color.fromARGB(argb.get()));
        } else {
            entity.setDefaultBackground(true);
        }
    }

    private Component text(ParkourCourse course, String language) {
        Locale target = Locale.forLanguageTag(language);
        Component name = texts.render(course.name(), target, null);
        List<Component> lines = new ArrayList<>();
        lines.add(locale.render("lobby.parkour.hologram.title", target, Placeholder.component("course", name)));
        Optional<LeaderboardEntry> record = records.apply(course.id());
        lines.add(record.isPresent()
                ? locale.render("lobby.parkour.hologram.record", target,
                        Placeholder.unparsed("player", record.get().name()),
                        Placeholder.unparsed("time", ParkourTimes.format(record.get().value())),
                        Placeholder.component("course", name))
                : locale.render("lobby.parkour.hologram.no-record", target, Placeholder.component("course", name)));
        lines.add(locale.render("lobby.parkour.hologram.hint", target, Placeholder.component("course", name)));
        return Component.join(JoinConfiguration.newlines(), lines);
    }

    private String language(Player player) {
        String language = PlayerLocales.of(player, profiles).getLanguage();
        return language.isEmpty() ? Locale.forLanguageTag(config.defaultLocale()).getLanguage() : language;
    }
}
