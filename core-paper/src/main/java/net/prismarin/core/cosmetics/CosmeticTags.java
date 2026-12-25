// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.cosmetics;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.cosmetics.Cosmetic;
import net.prismarin.api.event.Subscription;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.player.PlayerService;
import net.prismarin.core.CoreModules;
import net.prismarin.core.ModuleState;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.api.ChatDecorator;
import net.prismarin.core.api.TablistContributor;
import net.prismarin.core.chat.ChatDecorations;
import net.prismarin.core.nick.NickRegistry;
import net.prismarin.core.permission.PermissionSnapshots;
import net.prismarin.core.rank.RankFormatProvider;
import net.prismarin.core.tablist.TablistManager;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

@Singleton
public final class CosmeticTags {

    public static final String PLACEHOLDER = "tag";
    private static final long REFRESH_DELAY_TICKS = 10L;

    private final PrismarinCorePlugin plugin;
    private final ModuleState modules;
    private final ChatDecorations chat;
    private final TablistManager tablist;
    private final NickRegistry nicks;
    private final PermissionSnapshots snapshots;
    private final CosmeticTexts texts;
    private final LocaleService locale;
    private final RankFormatProvider ranks;
    private final TagDisplay display;
    private final List<Subscription> registrations = new CopyOnWriteArrayList<>();
    private final AtomicBoolean refreshing = new AtomicBoolean();

    @Inject
    public CosmeticTags(PrismarinCorePlugin plugin, ModuleState modules, ChatDecorations chat, TablistManager tablist,
                        NickRegistry nicks, PermissionSnapshots snapshots, CosmeticTexts texts, LocaleService locale,
                        RankFormatProvider ranks) {
        this.plugin = plugin;
        this.modules = modules;
        this.chat = chat;
        this.tablist = tablist;
        this.nicks = nicks;
        this.snapshots = snapshots;
        this.texts = texts;
        this.locale = locale;
        this.ranks = ranks;
        this.display = new TagDisplay(nicks::nicked, (tag, language) -> texts.text(tag.text(), language, null));
    }

    void start(CosmeticSettings.Tags settings) {
        display.configure(settings);
        if (!registrations.isEmpty()) {
            return;
        }
        if (modules.enabled(CoreModules.CHAT)) {
            registrations.add(chat.register(decorator()));
        }
        if (modules.enabled(CoreModules.TABLIST)) {
            registrations.add(tablist.register(contributor()));
        }
    }

    void stop() {
        registrations.forEach(Subscription::unsubscribe);
        registrations.clear();
        display.clear();
    }

    void configure(CosmeticSettings.Tags settings) {
        display.configure(settings);
        refreshTablist();
    }

    void wear(Player player, Cosmetic tag) {
        if (display.wear(player.getUniqueId(), tag)) {
            refreshTablist();
        }
    }

    void forget(UUID player) {
        display.forget(player);
    }

    boolean nicked(Player player) {
        return nicks.nicked(player.getUniqueId());
    }

    Optional<Component> shown(UUID player, UUID viewer) {
        Player wearer = player == null ? null : plugin.getServer().getPlayer(player);
        if (wearer == null) {
            return Optional.empty();
        }
        Player looking = viewer == null ? null : plugin.getServer().getPlayer(viewer);
        return display.shown(player, viewer, () -> seesThroughNicks(looking),
                () -> texts.language(looking != null ? looking : wearer));
    }

    Component preview(Player player, Cosmetic tag, Locale language) {
        Component shown = display.render(tag, language);
        CosmeticSettings.Tags settings = display.settings();
        Component placed = settings.chat() ? shown : Component.empty();
        TextColor chatColor = ranks.chatColor(player);
        Component message = texts.render(language, "cosmetics.menu.tag-message");
        Map<String, Component> extra = new LinkedHashMap<>(chat.placeholders(player, player));
        extra.put(PLACEHOLDER, shown);
        List<TagResolver> resolvers = new ArrayList<>();
        resolvers.add(Placeholder.component("prefix", settings.position().prefix(ranks.prefix(player), placed)));
        resolvers.add(Placeholder.component("name", Component.text(player.getName(), ranks.nameColor(player))));
        resolvers.add(Placeholder.component("suffix", settings.position().suffix(ranks.suffix(player), placed)));
        resolvers.add(Placeholder.component("message", chatColor == null ? message : message.colorIfAbsent(chatColor)));
        extra.forEach((key, value) -> resolvers.add(Placeholder.component(key, value)));
        return locale.render("chat.line", language, player.getUniqueId(), resolvers.toArray(TagResolver[]::new))
                .colorIfAbsent(NamedTextColor.WHITE);
    }

    private ChatDecorator decorator() {
        return new ChatDecorator() {
            @Override
            public Component prefix(Player source, Audience viewer) {
                return inChat(TagPosition.BEFORE_RANK, source, viewer);
            }

            @Override
            public Component afterRank(Player source, Audience viewer) {
                return inChat(TagPosition.AFTER_RANK, source, viewer);
            }

            @Override
            public Component suffix(Player source, Audience viewer) {
                return inChat(TagPosition.AFTER_NAME, source, viewer);
            }

            @Override
            public Map<String, Component> placeholders(Player source, Audience viewer) {
                Player reader = viewer instanceof Player player ? player : null;
                return Map.of(PLACEHOLDER, display.shown(source.getUniqueId(), id(reader),
                        () -> seesThroughNicks(reader), () -> language(viewer)).orElse(Component.empty()));
            }
        };
    }

    private TablistContributor contributor() {
        return new TablistContributor() {
            @Override
            public Component prefix(Player viewer, Player target) {
                return inTablist(TagPosition.BEFORE_RANK, viewer, target);
            }

            @Override
            public Component afterRank(Player viewer, Player target) {
                return inTablist(TagPosition.AFTER_RANK, viewer, target);
            }

            @Override
            public Component suffix(Player viewer, Player target) {
                return inTablist(TagPosition.AFTER_NAME, viewer, target);
            }
        };
    }

    private Component inChat(TagPosition at, Player source, Audience viewer) {
        Player reader = viewer instanceof Player player ? player : null;
        return display.chat(at, source.getUniqueId(), id(reader), () -> seesThroughNicks(reader),
                () -> language(viewer));
    }

    private Component inTablist(TagPosition at, Player viewer, Player target) {
        return display.tablist(at, target.getUniqueId(), viewer.getUniqueId(), () -> seesThroughNicks(viewer),
                () -> texts.language(viewer));
    }

    private boolean seesThroughNicks(Player viewer) {
        return viewer != null && snapshots.has(viewer, PlayerService.REAL_NAME_PERMISSION);
    }

    private Locale language(Audience viewer) {
        return texts.language(viewer instanceof CommandSender sender ? sender : null);
    }

    private static UUID id(Player player) {
        return player == null ? null : player.getUniqueId();
    }

    private void refreshTablist() {
        if (!modules.enabled(CoreModules.TABLIST) || !plugin.isEnabled() || !refreshing.compareAndSet(false, true)) {
            return;
        }
        try {
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                refreshing.set(false);
                tablist.refresh();
            }, REFRESH_DELAY_TICKS);
        } catch (RuntimeException e) {
            refreshing.set(false);
            plugin.getLogger().log(Level.FINE, "Skipped a tab list refresh for tags while the plugin is stopping", e);
        }
    }
}
