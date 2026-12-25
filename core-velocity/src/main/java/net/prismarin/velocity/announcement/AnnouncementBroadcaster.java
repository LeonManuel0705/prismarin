// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.announcement;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.title.Title;
import net.prismarin.api.announcement.Announcement;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.shared.locale.BrandingTags;
import net.prismarin.shared.text.Numbers;
import net.prismarin.velocity.locale.ProxyMessages;

final class AnnouncementBroadcaster {

    private static final Pattern LINE_BREAK = Pattern.compile("\\r?\\n|<newline>|<br>", Pattern.CASE_INSENSITIVE);
    private static final String NO_VALUE = "announcements.no-value";
    private static final Set<String> BUILT_IN = Set.of("player", "server", "server_display", "online");
    private static final TagResolver RESERVED = TagResolver.resolver(TagResolver.standard(),
            BrandingTags.resolver(Branding.DEFAULT));

    private record Shown(Player player, BossBar bar) {
    }

    private final Object plugin;
    private final ProxyServer proxy;
    private final ProxyMessages messages;
    private final ServerDirectory directory;
    private final Map<UUID, BossBar> bars = new HashMap<>();

    AnnouncementBroadcaster(Object plugin, ProxyServer proxy, ProxyMessages messages, ServerDirectory directory) {
        this.plugin = plugin;
        this.proxy = proxy;
        this.messages = messages;
        this.directory = directory;
    }

    void show(Announcement announcement, List<Player> recipients, Map<String, String> extra, int online) {
        List<Shown> shown = new ArrayList<>();
        for (Player player : recipients) {
            Locale locale = messages.localeOf(player);
            String text = announcement.text(locale, messages.fallback());
            TagResolver[] resolvers = resolvers(player.getUsername(), server(player, locale), locale, extra, online);
            switch (announcement.display()) {
                case CHAT -> player.sendMessage(format(text, resolvers));
                case ACTION_BAR -> player.sendActionBar(format(oneLine(text), resolvers));
                case BOSS_BAR -> shown.add(new Shown(player, bossBar(player, format(oneLine(text), resolvers),
                        announcement.bossBar())));
                case TITLE -> title(player, text, resolvers, announcement.title());
            }
        }
        if (!shown.isEmpty()) {
            countdown(shown, announcement.bossBar().seconds());
        }
    }

    Component preview(CommandSource source, Announcement announcement, int online) {
        Locale locale = messages.localeOf(source);
        String player = source instanceof Player viewer ? viewer.getUsername() : noValue(locale);
        String server = source instanceof Player viewer ? server(viewer, locale) : noValue(locale);
        return format(announcement.text(locale, messages.fallback()),
                resolvers(player, server, locale, Map.of(), online));
    }

    void forget(UUID player) {
        synchronized (bars) {
            bars.remove(player);
        }
    }

    void clear() {
        synchronized (bars) {
            bars.forEach((player, bar) -> proxy.getPlayer(player).ifPresent(online -> online.hideBossBar(bar)));
            bars.clear();
        }
    }

    static boolean reserved(String key) {
        return BUILT_IN.contains(key) || RESERVED.has(key);
    }

    static String[] titleLines(String text) {
        Matcher matcher = LINE_BREAK.matcher(text);
        if (!matcher.find()) {
            return new String[]{text, ""};
        }
        return new String[]{text.substring(0, matcher.start()), text.substring(matcher.end())};
    }

    static String oneLine(String text) {
        return LINE_BREAK.matcher(text).replaceAll(" ");
    }

    static float progress(int elapsed, int seconds) {
        if (seconds <= 0) {
            return 0F;
        }
        return Math.clamp(1F - elapsed / (float) seconds, 0F, 1F);
    }

    private TagResolver[] resolvers(String player, String server, Locale locale, Map<String, String> extra,
                                    int online) {
        List<TagResolver> resolvers = new ArrayList<>();
        resolvers.add(Placeholder.unparsed("player", player));
        resolvers.add(Placeholder.unparsed("server", server));
        resolvers.add(Placeholder.unparsed("server_display", directory.byName(server)
                .map(NetworkServer::displayName).orElse(server)));
        resolvers.add(Placeholder.unparsed("online", Numbers.format(online, locale)));
        extra.forEach((key, value) -> {
            if (!reserved(key)) {
                resolvers.add(Placeholder.unparsed(key, value));
            }
        });
        return resolvers.toArray(TagResolver[]::new);
    }

    private Component format(String text, TagResolver... resolvers) {
        return messages.locale().format(text, resolvers);
    }

    private String server(Player player, Locale locale) {
        return player.getCurrentServer().map(connection -> connection.getServerInfo().getName())
                .orElseGet(() -> noValue(locale));
    }

    private String noValue(Locale locale) {
        return messages.locale().raw(NO_VALUE, locale);
    }

    private void title(Player player, String text, TagResolver[] resolvers, Announcement.TitleOptions options) {
        String[] lines = titleLines(text);
        Title.Times times = Title.Times.times(Duration.ofMillis(options.fadeInMillis()),
                Duration.ofMillis(options.stayMillis()), Duration.ofMillis(options.fadeOutMillis()));
        player.showTitle(Title.title(format(lines[0], resolvers),
                lines[1].isBlank() ? Component.empty() : format(lines[1], resolvers), times));
    }

    private BossBar bossBar(Player player, Component name, Announcement.BossBarOptions options) {
        BossBar bar = BossBar.bossBar(name, 1F, options.color(), options.overlay());
        synchronized (bars) {
            BossBar previous = bars.put(player.getUniqueId(), bar);
            if (previous != null) {
                player.hideBossBar(previous);
            }
            player.showBossBar(bar);
        }
        return bar;
    }

    private void countdown(List<Shown> shown, int seconds) {
        AtomicInteger elapsed = new AtomicInteger();
        proxy.getScheduler().buildTask(plugin, task -> {
            int now = elapsed.incrementAndGet();
            boolean over = now >= seconds;
            synchronized (bars) {
                for (Shown entry : shown) {
                    UUID player = entry.player().getUniqueId();
                    if (bars.get(player) != entry.bar()) {
                        continue;
                    }
                    if (over) {
                        bars.remove(player);
                        entry.player().hideBossBar(entry.bar());
                    } else {
                        entry.bar().progress(progress(now, seconds));
                    }
                }
            }
            if (over) {
                task.cancel();
            }
        }).delay(1, TimeUnit.SECONDS).repeat(1, TimeUnit.SECONDS).schedule();
    }
}
