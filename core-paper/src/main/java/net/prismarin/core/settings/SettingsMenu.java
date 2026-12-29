// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.settings;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.api.settings.PlayerSetting;
import net.prismarin.core.api.settings.PlayerSettingChangedEvent;
import net.prismarin.core.api.settings.PlayerSettingsService;
import net.prismarin.core.api.settings.SettingGroup;
import net.prismarin.core.api.settings.SettingText;
import net.prismarin.core.gui.ItemBuilder;
import net.prismarin.core.gui.ItemText;
import net.prismarin.core.gui.Menu;
import net.prismarin.core.gui.MenuButton;
import net.prismarin.core.gui.MenuService;
import net.prismarin.core.gui.MenuStyle;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.core.social.SocialClient;
import net.prismarin.core.social.SocialView;
import net.prismarin.shared.text.LoreWrap;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

@Singleton
public final class SettingsMenu {

    private static final long LOAD_TIMEOUT_MILLIS = 3_000L;
    private static final String KEY = "settings.menu.";

    private sealed interface Entry permits Social, Registered {
    }

    private record Social(SocialView.Setting setting) implements Entry {
    }

    private record Registered(PlayerSetting setting, List<String> options, String value) implements Entry {

        private Registered {
            options = List.copyOf(options);
        }
    }

    private record State(Consumer<Player> back, List<SocialView.Setting> social, List<Registered> registered) {

        private State {
            social = List.copyOf(social);
            registered = List.copyOf(registered);
        }

        private State withSocial(List<SocialView.Setting> fresh) {
            return new State(back, fresh, registered);
        }

        private State withValue(String key, String value) {
            return new State(back, social, registered.stream()
                    .map(entry -> entry.setting().key().equals(key)
                            ? new Registered(entry.setting(), entry.options(), value) : entry)
                    .toList());
        }
    }

    private final PrismarinCorePlugin plugin;
    private final MenuService menus;
    private final MenuStyle style;
    private final LocaleService locale;
    private final ProfileService profiles;
    private final SocialClient client;
    private final PaperPlayerSettings settings;
    private final Set<UUID> opening = ConcurrentHashMap.newKeySet();
    private final Set<UUID> changing = ConcurrentHashMap.newKeySet();

    @Inject
    public SettingsMenu(PrismarinCorePlugin plugin, MenuService menus, MenuStyle style, LocaleService locale,
                        ProfileService profiles, SocialClient client, PaperPlayerSettings settings) {
        this.plugin = plugin;
        this.menus = menus;
        this.style = style;
        this.locale = locale;
        this.profiles = profiles;
        this.client = client;
        this.settings = settings;
    }

    public boolean available(Player player) {
        if (!settings.visible(player).isEmpty()) {
            return true;
        }
        return client.known(player) && personal(client.features(player));
    }

    public void open(Player player, Consumer<Player> back) {
        if (profiles.getCached(player.getUniqueId()).isEmpty()) {
            player.sendMessage(locale.render("general.profile-not-loaded", locale(player)));
            return;
        }
        UUID uuid = player.getUniqueId();
        if (!opening.add(uuid)) {
            return;
        }
        List<CompletableFuture<Registered>> loads = new ArrayList<>();
        for (PlayerSetting setting : settings.visible(player)) {
            List<String> options = settings.options(player, setting);
            loads.add(settings.load(player, setting, options)
                    .orTimeout(LOAD_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
                    .thenApply(value -> new Registered(setting, options, value))
                    .exceptionally(error -> null));
        }
        CompletableFuture<List<SocialView.Setting>> social = social(player);
        CompletableFuture.allOf(Stream.concat(loads.stream(), Stream.of(social)).toArray(CompletableFuture[]::new))
                .whenComplete((unused, error) -> main(() -> {
                    opening.remove(uuid);
                    if (!player.isOnline()) {
                        return;
                    }
                    List<Registered> shown = loads.stream().map(load -> load.getNow(null)).filter(Objects::nonNull)
                            .toList();
                    render(player, new State(back, social.getNow(List.of()), shown), 0);
                }, () -> opening.remove(uuid)));
    }

    static boolean personal(SocialView.Features features) {
        return features.settings() && (features.friends() || features.party() || features.messages()
                || features.clans());
    }

    private CompletableFuture<List<SocialView.Setting>> social(Player player) {
        CompletableFuture<SocialView.Features> features = client.known(player)
                ? CompletableFuture.completedFuture(client.features(player))
                : client.hello(player).thenApply(SocialView::features);
        return features.thenCompose(found -> personal(found)
                        ? client.view(player, SocialClient.VIEW_SETTINGS, 0).thenApply(SocialView::settings)
                        : CompletableFuture.completedFuture(List.<SocialView.Setting>of()))
                .exceptionally(error -> List.of());
    }

    private void render(Player player, State state, int page) {
        Locale target = locale(player);
        List<SettingGroup> groups = settings.menuGroups();
        Map<String, List<Entry>> entries = new LinkedHashMap<>();
        groups.forEach(group -> entries.put(group.key(), new ArrayList<>()));
        for (SocialView.Setting setting : state.social()) {
            if (!setting.options().isEmpty() && settings.socialVisible(setting.key())) {
                entries.get(PlayerSettingsService.GROUP_SOCIAL).add(new Social(setting));
            }
        }
        for (Registered registered : state.registered()) {
            String group = settings.groupOf(registered.setting());
            entries.getOrDefault(group, entries.get(PlayerSettingsService.GROUP_GAME)).add(registered);
        }
        List<SettingsLayout.Page> pages = SettingsLayout.pages(groups.stream()
                .map(group -> new SettingsLayout.GroupSize(group.key(), entries.get(group.key()).size()))
                .toList());
        int current = Math.clamp(page, 0, pages.size() - 1);
        SettingsLayout.Page shown = pages.get(current);
        int rows = shown.menuRows();
        Menu menu = new Menu(locale.render(KEY + "title", target), rows);
        style.fill(menu);
        menu.button(SettingsLayout.infoSlot(), MenuButton.display(info(target, current, pages.size())));
        if (shown.rows().isEmpty()) {
            menu.button(SettingsLayout.emptySlot(), MenuButton.display(ItemBuilder.of(Material.LIGHT_GRAY_DYE)
                    .name(locale.render(KEY + "empty.name", target))
                    .lore(locale.render(KEY + "empty.lore", target))
                    .build()));
        }
        for (int i = 0; i < shown.rows().size(); i++) {
            SettingsLayout.Row row = shown.rows().get(i);
            int menuRow = i + 1;
            List<Entry> group = entries.get(row.group());
            if (row.header()) {
                groups.stream().filter(candidate -> candidate.key().equals(row.group())).findFirst()
                        .ifPresent(found -> menu.button(SettingsLayout.headerSlot(menuRow),
                                MenuButton.display(header(player, target, found))));
            }
            List<Integer> slots = SettingsLayout.slots(menuRow, row.count());
            for (int j = 0; j < row.count(); j++) {
                Entry entry = group.get(row.from() + j);
                menu.button(slots.get(j), switch (entry) {
                    case Social social -> socialButton(target, social.setting(), state, current);
                    case Registered registered -> registeredButton(player, target, registered, state, current);
                });
            }
        }
        if (state.back() != null) {
            menu.button(SettingsLayout.backSlot(rows), style.back(target, state.back()));
        }
        menu.button(SettingsLayout.closeSlot(rows), style.close(target));
        if (current > 0) {
            menu.button(SettingsLayout.previousSlot(rows), new MenuButton(ItemBuilder.of(Material.ARROW)
                    .name(locale.render("menu.previous", target)).build(),
                    context -> render(context.player(), state, current - 1)));
        }
        if (current + 1 < pages.size()) {
            menu.button(SettingsLayout.nextSlot(rows), new MenuButton(ItemBuilder.of(Material.ARROW)
                    .name(locale.render("menu.next", target)).build(),
                    context -> render(context.player(), state, current + 1)));
        }
        menus.open(player, menu);
    }

    private ItemStack info(Locale target, int page, int pages) {
        List<Component> lore = new ArrayList<>();
        lore.add(locale.render(KEY + "info.lore", target));
        if (pages > 1) {
            lore.add(locale.render(KEY + "info.page", target,
                    Placeholder.unparsed("page", String.valueOf(page + 1)),
                    Placeholder.unparsed("pages", String.valueOf(pages))));
        }
        return ItemBuilder.of(Material.COMPARATOR)
                .name(locale.render(KEY + "info.name", target))
                .lore(lore)
                .build();
    }

    private ItemStack header(Player player, Locale target, SettingGroup group) {
        Component name = text(group.name(), player, target).orElseGet(() -> Component.text(group.key()));
        return ItemBuilder.of(group.icon()).name(name).build();
    }

    private MenuButton socialButton(Locale target, SocialView.Setting setting, State state, int page) {
        List<Component> lore = new ArrayList<>();
        for (String option : setting.options()) {
            lore.add(optionLine(target, option.equals(setting.value()), socialValue(target, option)));
        }
        String previous = SettingValues.previous(setting.options(), setting.value());
        clickLines(target, lore, socialValue(target, setting.next()), setting.options().size() > 2
                ? socialValue(target, previous) : null);
        ItemStack icon = ItemBuilder.of(socialIcon(setting.key(), setting.value()))
                .name(locale.render("friends.menu.setting." + setting.key(), target))
                .lore(lore)
                .build();
        return new MenuButton(icon, context -> {
            Player clicker = context.player();
            UUID uuid = clicker.getUniqueId();
            if (!changing.add(uuid)) {
                return;
            }
            String option = context.clickType().isRightClick() ? previous : setting.next();
            client.onMain(client.setting(clicker, setting.key(), option), (view, error) -> {
                changing.remove(uuid);
                if (!clicker.isOnline()) {
                    return;
                }
                if (error != null) {
                    if (!(PaperPlayerSettings.unwrap(error) instanceof SocialClient.BusyException)) {
                        clicker.sendMessage(locale.render("friends.menu.unavailable", locale(clicker)));
                    }
                    return;
                }
                played(clicker);
                render(clicker, state.withSocial(view.settings()), page);
            });
        });
    }

    private MenuButton registeredButton(Player player, Locale target, Registered entry, State state, int page) {
        PlayerSetting setting = entry.setting();
        List<String> options = entry.options();
        List<Component> lore = new ArrayList<>();
        for (SettingText line : setting.description()) {
            text(line, player, target).filter(component -> !Component.empty().equals(component)).ifPresent(lore::add);
        }
        if (!lore.isEmpty()) {
            lore.add(Component.empty());
        }
        for (String option : options) {
            lore.add(optionLine(target, option.equals(entry.value()), label(player, target, setting, option)));
        }
        String next = SettingValues.next(options, entry.value());
        String previous = SettingValues.previous(options, entry.value());
        clickLines(target, lore, label(player, target, setting, next), options.size() > 2
                ? label(player, target, setting, previous) : null);
        Component name = text(setting.name(), player, target).orElseGet(() -> Component.text(setting.key()));
        ItemStack icon = icon(player, setting, entry.value());
        icon.editMeta(meta -> {
            meta.displayName(ItemText.sanitize(name));
            meta.lore(LoreWrap.fit(lore).stream().map(ItemText::sanitize).toList());
        });
        return new MenuButton(icon, context -> {
            Player clicker = context.player();
            UUID uuid = clicker.getUniqueId();
            if (!changing.add(uuid)) {
                return;
            }
            String option = context.clickType().isRightClick() ? previous : next;
            settings.change(clicker, setting, option, PlayerSettingChangedEvent.Source.MENU)
                    .whenComplete((value, error) -> main(() -> {
                        changing.remove(uuid);
                        if (!clicker.isOnline()) {
                            return;
                        }
                        if (error != null) {
                            clicker.sendMessage(locale.render(KEY + "failed", locale(clicker)));
                            open(clicker, state.back());
                            return;
                        }
                        played(clicker);
                        render(clicker, state.withValue(setting.key(), value), page);
                    }, () -> changing.remove(uuid)));
        });
    }

    private void clickLines(Locale target, List<Component> lore, Component next, Component previous) {
        lore.add(Component.empty());
        lore.add(locale.render(KEY + "click", target, Placeholder.component("value", next)));
        if (previous != null) {
            lore.add(locale.render(KEY + "click-back", target, Placeholder.component("value", previous)));
        }
    }

    private Component optionLine(Locale target, boolean selected, Component value) {
        return locale.render(selected ? KEY + "selected" : KEY + "option", target,
                Placeholder.component("value", value));
    }

    private Component socialValue(Locale target, String option) {
        return locale.render("friends.value." + option, target);
    }

    private Component label(Player player, Locale target, PlayerSetting setting, String option) {
        return attempt(setting, () -> setting.label().render(player, target, option, locale))
                .orElseGet(() -> Component.text(option));
    }

    private Optional<Component> text(SettingText text, Player player, Locale target) {
        try {
            return Optional.ofNullable(text.render(player, target, locale));
        } catch (RuntimeException | LinkageError e) {
            return Optional.empty();
        }
    }

    private ItemStack icon(Player player, PlayerSetting setting, String option) {
        ItemStack icon = attempt(setting, () -> setting.icon().icon(player, option)).orElse(null);
        if (icon == null || icon.getType().isAir() || !icon.getType().isItem()) {
            return new ItemStack(Material.COMPARATOR);
        }
        return icon.clone();
    }

    private <T> Optional<T> attempt(PlayerSetting setting, Supplier<T> action) {
        try {
            return Optional.ofNullable(action.get());
        } catch (RuntimeException | LinkageError e) {
            plugin.getLogger().fine("The setting '" + setting.key() + "' could not be drawn: " + e);
            return Optional.empty();
        }
    }

    private void played(Player player) {
        settings.file().sound().ifPresent(sound -> player.playSound(sound, Sound.Emitter.self()));
    }

    private void main(Runnable task, Runnable stopped) {
        if (!plugin.isEnabled()) {
            stopped.run();
            return;
        }
        try {
            plugin.getServer().getScheduler().runTask(plugin, task);
        } catch (RuntimeException e) {
            stopped.run();
        }
    }

    static Material socialIcon(String key, String value) {
        if ("off".equals(value) || "nobody".equals(value)) {
            return Material.GRAY_DYE;
        }
        return switch (key) {
            case "requests" -> Material.WRITABLE_BOOK;
            case "notifications" -> Material.BELL;
            case "jump" -> Material.ENDER_PEARL;
            case "party-invites" -> Material.CAKE;
            case "messages" -> Material.PAPER;
            case "clan-invites" -> Material.WHITE_BANNER;
            default -> Material.COMPARATOR;
        };
    }

    private Locale locale(Player player) {
        return PlayerLocales.of(player, profiles);
    }
}
