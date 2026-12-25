// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.home;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.home.Home;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.command.CurrencyNames;
import net.prismarin.core.gui.ChatPrompt;
import net.prismarin.core.gui.ItemBuilder;
import net.prismarin.core.gui.Menu;
import net.prismarin.core.gui.MenuButton;
import net.prismarin.core.gui.MenuService;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.shared.text.Numbers;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

@Singleton
public final class HomeMenu {

    private static final String KEY = "homes.menu.";

    public record Owner(UUID uuid, String name, boolean self) {
    }

    private final PrismarinCorePlugin plugin;
    private final MenuService menus;
    private final LocaleService locale;
    private final ProfileService profiles;
    private final PaperHomes homes;
    private final ChatPrompt prompt;
    private final Set<UUID> busy = ConcurrentHashMap.newKeySet();

    @Inject
    public HomeMenu(PrismarinCorePlugin plugin, MenuService menus, LocaleService locale,
                    ProfileService profiles, PaperHomes homes, ChatPrompt prompt) {
        this.plugin = plugin;
        this.menus = menus;
        this.locale = locale;
        this.profiles = profiles;
        this.homes = homes;
        this.prompt = prompt;
    }

    public static Owner self(Player player) {
        return new Owner(player.getUniqueId(), player.getName(), true);
    }

    public void open(Player viewer, Owner owner, int page) {
        UUID uuid = viewer.getUniqueId();
        if (!busy.add(uuid)) {
            return;
        }
        homes.homes(owner.uuid()).whenComplete((list, error) -> main(() -> {
            busy.remove(uuid);
            if (!viewer.isOnline()) {
                return;
            }
            if (error != null || list == null) {
                send(viewer, "homes.failed");
                return;
            }
            render(viewer, owner, list, page);
        }, () -> busy.remove(uuid)));
    }

    public void show(Player viewer, Owner owner, List<Home> list) {
        render(viewer, owner, list, 0);
    }

    private void render(Player viewer, Owner owner, List<Home> list, int page) {
        Locale target = language(viewer);
        HomeMenuLayout layout = homes.settings().menu();
        HomeMenuLayout.ListMenu shape = layout.list();
        int perPage = shape.perPage();
        Menu menu = new Menu(title(viewer, owner, list.size(), target), shape.rows());
        int current = HomeLayout.page(page, list.size(), perPage);
        List<Integer> slots = shape.homeSlots();
        List<Home> shown = HomeLayout.onPage(list, current, perPage);
        for (int index = 0; index < shown.size(); index++) {
            menu.button(slots.get(index), homeButton(owner, shown.get(index), target));
        }
        if (list.isEmpty()) {
            String lore = HomeLayout.emptyLoreKey(owner.self(), homes.settings().command("sethome"),
                    homes.maySetHere(viewer));
            menu.button(shape.empty().slot(), MenuButton.display(ItemBuilder.of(material(shape.empty(),
                            DefaultMaterial.EMPTY))
                    .name(locale.render(KEY + "empty.name", target))
                    .lore(locale.render(lore, target))
                    .build()));
        }
        if (current > 0) {
            menu.button(shape.previous().slot(), MenuButton.of(ItemBuilder.of(material(shape.previous(),
                    DefaultMaterial.ARROW)).name(locale.render("menu.previous", target)).build(),
                    player -> render(player, owner, list, current - 1)));
        }
        if (current + 1 < HomeLayout.pages(list.size(), perPage)) {
            menu.button(shape.next().slot(), MenuButton.of(ItemBuilder.of(material(shape.next(),
                    DefaultMaterial.ARROW)).name(locale.render("menu.next", target)).build(),
                    player -> render(player, owner, list, current + 1)));
        }
        menu.button(shape.close().slot(), close(shape.close(), target));
        fill(menu, layout);
        menus.open(viewer, menu);
    }

    private Component title(Player viewer, Owner owner, int count, Locale target) {
        TagResolver amount = Placeholder.unparsed("count", Numbers.format(count, target));
        if (!owner.self()) {
            return locale.render(KEY + "title-other", target, amount, Placeholder.unparsed("player", owner.name()));
        }
        int limit = homes.limit(viewer);
        if (limit == HomeLimits.UNLIMITED) {
            return locale.render(KEY + "title-unlimited", target, amount);
        }
        return locale.render(KEY + "title", target, amount,
                Placeholder.unparsed("limit", Numbers.format(limit, target)));
    }

    private MenuButton homeButton(Owner owner, Home home, Locale target) {
        List<Component> lore = new ArrayList<>(details(home, target));
        if (owner.self()) {
            homes.travel().charge(homes.settings().teleport()).ifPresent(currency -> lore.add(cost(currency,
                    target)));
        }
        lore.add(Component.empty());
        lore.add(locale.render(KEY + "home.click", target));
        lore.add(locale.render(KEY + "home.right-click", target));
        ItemStack icon = ItemBuilder.of(material(home.icon()))
                .name(locale.render(KEY + "home.name", target, Placeholder.unparsed("home", home.name())))
                .lore(lore)
                .build();
        return new MenuButton(icon, context -> {
            Player clicker = context.player();
            if (context.clickType().isRightClick()) {
                edit(clicker, owner, home);
            } else if (context.clickType().isLeftClick()) {
                menus.close(clicker);
                teleport(clicker, owner, home);
            }
        });
    }

    private void teleport(Player viewer, Owner owner, Home home) {
        act(viewer, () -> homes.home(owner.uuid(), home.name()), (player, found) -> found.ifPresentOrElse(
                current -> homes.teleport(player, current, owner, false,
                        HomeCommand.retry(homes.settings(), owner, current)),
                () -> send(player, "homes.not-found", Placeholder.unparsed("home", home.name()))));
    }

    private List<Component> details(Home home, Locale target) {
        return List.of(
                locale.render(KEY + "home.server", target,
                        Placeholder.component("server", homes.travel().serverName(home.location().server()))),
                locale.render(KEY + "home.world", target, Placeholder.unparsed("world", home.location().world())),
                locale.render(KEY + "home.position", target,
                        Placeholder.unparsed("x", String.valueOf(home.location().blockX())),
                        Placeholder.unparsed("y", String.valueOf(home.location().blockY())),
                        Placeholder.unparsed("z", String.valueOf(home.location().blockZ()))));
    }

    private Component cost(Currency currency, Locale target) {
        return locale.render(KEY + "home.cost", target,
                Placeholder.unparsed("amount", Numbers.format(homes.settings().teleport().cost(), target)),
                Placeholder.component("currency", CurrencyNames.render(locale, currency, target)));
    }

    private ItemStack preview(Home home, Locale target) {
        return ItemBuilder.of(material(home.icon()))
                .name(locale.render(KEY + "home.name", target, Placeholder.unparsed("home", home.name())))
                .lore(details(home, target))
                .build();
    }

    private void edit(Player viewer, Owner owner, Home home) {
        Locale target = language(viewer);
        HomeMenuLayout layout = homes.settings().menu();
        HomeMenuLayout.EditMenu shape = layout.edit();
        Menu menu = new Menu(locale.render(KEY + "edit.title", target, Placeholder.unparsed("home", home.name())),
                shape.rows());
        menu.button(shape.preview(), MenuButton.display(preview(home, target)));
        menu.button(shape.icon().slot(), MenuButton.of(action(material(shape.icon(), DefaultMaterial.ICON),
                "edit.icon", target), player -> picker(player, owner, home)));
        menu.button(shape.rename().slot(), MenuButton.of(action(material(shape.rename(), DefaultMaterial.RENAME),
                "edit.rename", target), player -> rename(player, owner, home)));
        menu.button(shape.move().slot(), MenuButton.of(action(material(shape.move(), DefaultMaterial.MOVE),
                "edit.move", target), player -> move(player, owner, home)));
        menu.button(shape.delete().slot(), MenuButton.of(action(material(shape.delete(), DefaultMaterial.CLOSE),
                "edit.delete", target), player -> confirmDelete(player, owner, home)));
        menu.button(shape.back().slot(), back(shape.back(), target, player -> open(player, owner, 0)));
        menu.button(shape.close().slot(), close(shape.close(), target));
        fill(menu, layout);
        menus.open(viewer, menu);
    }

    private ItemStack action(Material material, String key, Locale target) {
        return ItemBuilder.of(material)
                .name(locale.render(KEY + key + ".name", target))
                .lore(locale.render(KEY + key + ".lore", target))
                .build();
    }

    private void picker(Player viewer, Owner owner, Home home) {
        Locale target = language(viewer);
        List<String> icons = homes.settings().icons().stream()
                .filter(icon -> known(icon).isPresent())
                .limit(HomeLayout.PER_PAGE)
                .toList();
        int rows = HomeLayout.pickerRows(icons.size());
        HomeMenuLayout layout = homes.settings().menu();
        Menu menu = new Menu(locale.render(KEY + "icons.title", target, Placeholder.unparsed("home", home.name())),
                rows);
        List<Integer> slots = HomeLayout.slots();
        String current = home.icon().isEmpty() ? homes.settings().defaultIcon() : home.icon();
        for (int index = 0; index < icons.size(); index++) {
            String icon = icons.get(index);
            ItemStack item = ItemBuilder.of(known(icon).orElse(Material.RED_BED))
                    .lore(locale.render(icon.equals(current) ? KEY + "icons.current" : KEY + "icons.choose", target))
                    .glow(icon.equals(current))
                    .build();
            menu.button(slots.get(index), MenuButton.of(item, player -> chooseIcon(player, owner, home, icon)));
        }
        menu.button((rows - 1) * 9, back(layout.edit().back(), target, player -> edit(player, owner, home)));
        menu.button(rows * 9 - 1, close(layout.edit().close(), target));
        fill(menu, layout);
        menus.open(viewer, menu);
    }

    private void chooseIcon(Player viewer, Owner owner, Home home, String icon) {
        act(viewer, () -> homes.icon(owner.uuid(), home, icon), (player, changed) -> {
            if (changed.isPresent()) {
                edit(player, owner, changed.get());
            } else {
                open(player, owner, 0);
            }
        });
    }

    private void rename(Player viewer, Owner owner, Home home) {
        menus.close(viewer);
        send(viewer, "homes.rename-prompt", Placeholder.unparsed("home", home.name()),
                Placeholder.unparsed("cancel", prompt.cancelWord(viewer)));
        prompt.ask(viewer, answer -> {
            Optional<String> name = Home.normalize(answer);
            if (name.isEmpty()) {
                send(viewer, "homes.invalid-name", Placeholder.unparsed("home", answer));
                return;
            }
            act(viewer, () -> homes.rename(owner.uuid(), home, name.get()), (player, outcome) -> {
                switch (outcome.result()) {
                    case RENAMED -> {
                        send(player, "homes.renamed", Placeholder.unparsed("old", home.name()),
                                Placeholder.unparsed("home", name.get()));
                        open(player, owner, 0);
                    }
                    case NAME_TAKEN -> send(player, "homes.name-taken", Placeholder.unparsed("home", name.get()));
                    case NOT_FOUND -> send(player, "homes.not-found", Placeholder.unparsed("home", home.name()));
                    case CANCELLED -> {
                    }
                }
            });
        });
    }

    private void move(Player viewer, Owner owner, Home home) {
        if (!homes.maySetHere(viewer)) {
            send(viewer, "homes.set-blocked");
            return;
        }
        act(viewer, () -> homes.move(owner.uuid(), home, homes.here(viewer)), (player, result) -> {
            switch (result) {
                case MOVED -> {
                    send(player, "homes.moved", Placeholder.unparsed("home", home.name()));
                    open(player, owner, 0);
                }
                case NOT_FOUND -> {
                    send(player, "homes.not-found", Placeholder.unparsed("home", home.name()));
                    open(player, owner, 0);
                }
                case CANCELLED -> {
                }
            }
        });
    }

    private void confirmDelete(Player viewer, Owner owner, Home home) {
        Locale target = language(viewer);
        HomeMenuLayout layout = homes.settings().menu();
        HomeMenuLayout.ConfirmMenu shape = layout.confirm();
        Menu menu = new Menu(locale.render(KEY + "delete.title", target, Placeholder.unparsed("home", home.name())),
                shape.rows());
        menu.button(shape.confirm().slot(), MenuButton.of(ItemBuilder.of(material(shape.confirm(),
                        DefaultMaterial.CONFIRM))
                .name(locale.render(KEY + "delete.confirm", target, Placeholder.unparsed("home", home.name())))
                .build(), player -> delete(player, owner, home)));
        menu.button(shape.preview(), MenuButton.display(preview(home, target)));
        menu.button(shape.cancel().slot(), MenuButton.of(ItemBuilder.of(material(shape.cancel(),
                        DefaultMaterial.CANCEL))
                .name(locale.render(KEY + "delete.cancel", target)).build(), player -> edit(player, owner, home)));
        fill(menu, layout);
        menus.open(viewer, menu);
    }

    private MenuButton back(HomeMenuLayout.Button button, Locale target, Consumer<Player> action) {
        return MenuButton.of(ItemBuilder.of(material(button, DefaultMaterial.ARROW))
                .name(locale.render("menu.back", target)).build(), action);
    }

    private MenuButton close(HomeMenuLayout.Button button, Locale target) {
        return MenuButton.of(ItemBuilder.of(material(button, DefaultMaterial.CLOSE))
                .name(locale.render("menu.close", target)).build(), menus::close);
    }

    private static void fill(Menu menu, HomeMenuLayout layout) {
        if (layout.filled()) {
            menu.fill(ItemBuilder.of(known(layout.filler()).orElse(Material.BLACK_STAINED_GLASS_PANE))
                    .name(Component.space()).build());
        }
    }

    private enum DefaultMaterial {
        EMPTY(Material.LIGHT_GRAY_DYE),
        ARROW(Material.ARROW),
        CLOSE(Material.BARRIER),
        ICON(Material.PAINTING),
        RENAME(Material.NAME_TAG),
        MOVE(Material.ENDER_PEARL),
        CONFIRM(Material.LIME_DYE),
        CANCEL(Material.RED_DYE);

        private final Material material;

        DefaultMaterial(Material material) {
            this.material = material;
        }
    }

    private static Material material(HomeMenuLayout.Button button, DefaultMaterial fallback) {
        return known(button.material()).orElse(fallback.material);
    }

    static List<String> unknownMaterials(HomeSettings settings) {
        List<String> problems = new ArrayList<>();
        for (String name : settings.menu().materials()) {
            if (known(name).isEmpty()) {
                problems.add("menu material " + name + " is no item of this server, the default item shows");
            }
        }
        for (String icon : settings.icons()) {
            if (known(icon).isEmpty()) {
                problems.add("icons entry " + icon + " is no item of this server, the menu leaves it out");
            }
        }
        if (known(settings.defaultIcon()).isEmpty()) {
            problems.add("default-icon " + settings.defaultIcon() + " is no item of this server, RED_BED shows");
        }
        return problems;
    }

    private void delete(Player viewer, Owner owner, Home home) {
        act(viewer, () -> homes.delete(owner.uuid(), home.name()), (player, deleted) -> {
            if (!deleted) {
                send(player, "homes.not-found", Placeholder.unparsed("home", home.name()));
            } else if (owner.self()) {
                send(player, "homes.deleted", Placeholder.unparsed("home", home.name()));
            } else {
                send(player, "homes.deleted-other", Placeholder.unparsed("home", home.name()),
                        Placeholder.unparsed("player", owner.name()));
            }
            open(player, owner, 0);
        });
    }

    private <T> void act(Player viewer, Supplier<CompletableFuture<T>> action, BiConsumer<Player, T> done) {
        UUID uuid = viewer.getUniqueId();
        if (!busy.add(uuid)) {
            return;
        }
        action.get().whenComplete((value, error) -> main(() -> {
            busy.remove(uuid);
            if (!viewer.isOnline()) {
                return;
            }
            if (error != null) {
                send(viewer, "homes.failed");
                return;
            }
            done.accept(viewer, value);
        }, () -> busy.remove(uuid)));
    }

    Material material(String icon) {
        return known(icon).or(() -> known(homes.settings().defaultIcon())).orElse(Material.RED_BED);
    }

    static Optional<Material> known(String icon) {
        if (icon == null || icon.isBlank()) {
            return Optional.empty();
        }
        Material material = Material.matchMaterial(icon);
        return material != null && material.isItem() && !material.isAir() ? Optional.of(material) : Optional.empty();
    }

    private void send(Player player, String key, TagResolver... values) {
        player.sendMessage(locale.render(key, language(player), values));
    }

    private Locale language(Player player) {
        return PlayerLocales.of(player, profiles);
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
}
