package net.prismarin.core.warp;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.warp.Warp;
import net.prismarin.api.warp.WarpRules;
import net.prismarin.api.warp.WarpService;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.gui.ChatPrompt;
import net.prismarin.core.gui.ItemBuilder;
import net.prismarin.core.gui.Menu;
import net.prismarin.core.gui.MenuButton;
import net.prismarin.core.gui.MenuService;
import net.prismarin.core.travel.MenuYaml;
import net.prismarin.core.travel.TravelSettings;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

@Singleton
public final class WarpMenu {

    private static final String KEY = "warps.menu.";
    private static final Set<String> HINTED = Set.of("category", "name", "description", "permission", "cost");

    private record Entry(Warp warp, WarpAccess access) {
    }

    private final PrismarinCorePlugin plugin;
    private final MenuService menus;
    private final PaperWarps warps;
    private final WarpTexts texts;
    private final WarpEditor editor;
    private final WarpTeleports teleports;
    private final ChatPrompt prompt;
    private final Set<UUID> busy = ConcurrentHashMap.newKeySet();

    @Inject
    public WarpMenu(PrismarinCorePlugin plugin, MenuService menus, PaperWarps warps, WarpTexts texts,
                    WarpEditor editor, WarpTeleports teleports, ChatPrompt prompt) {
        this.plugin = plugin;
        this.menus = menus;
        this.warps = warps;
        this.texts = texts;
        this.editor = editor;
        this.teleports = teleports;
        this.prompt = prompt;
    }

    public void open(Player viewer, boolean admin) {
        load(viewer, list -> render(viewer, list, admin, WarpLayout.ALL, 0));
    }

    public void openEdit(Player viewer, String name) {
        if (!editor.manages(viewer)) {
            return;
        }
        load(viewer, list -> list.stream().filter(warp -> warp.named(name)).findFirst().ifPresentOrElse(
                warp -> edit(viewer, warp, true),
                () -> texts.send(viewer, "warps.not-found", Placeholder.unparsed("warp", name))));
    }

    private void load(Player viewer, Consumer<List<Warp>> then) {
        UUID uuid = viewer.getUniqueId();
        if (!busy.add(uuid)) {
            return;
        }
        warps.warps().whenComplete((list, error) -> main(() -> {
            busy.remove(uuid);
            if (!viewer.isOnline()) {
                return;
            }
            if (error != null || list == null) {
                texts.send(viewer, "warps.failed");
                return;
            }
            then.accept(list);
        }, () -> busy.remove(uuid)));
    }

    private void render(Player viewer, List<Warp> all, boolean wanted, String tab, int page) {
        boolean admin = WarpLayout.adminList(wanted, () -> editor.manages(viewer));
        Locale target = texts.language(viewer);
        WarpSettings settings = warps.settings();
        WarpMenuLayout layout = settings.menu();
        WarpMenuLayout.ListMenu shape = layout.list();
        boolean manager = viewer.hasPermission(WarpService.PERMISSION_MANAGE);
        List<Entry> listed = all.stream()
                .map(warp -> new Entry(warp, admin ? WarpAccess.OPEN : warps.access(viewer, warp)))
                .filter(entry -> entry.access().listed())
                .toList();
        List<String> tabs = WarpLayout.tabs(settings.categoryIds(), listed.stream().map(Entry::warp).toList(), admin,
                shape.tabSlots().size());
        String current = WarpLayout.tab(tab, tabs);
        List<Entry> shown = listed.stream()
                .filter(entry -> current.equals(WarpLayout.ALL) || entry.warp().category().equals(current))
                .toList();
        int perPage = shape.perPage();
        int now = WarpLayout.page(page, shown.size(), perPage);
        Menu menu = new Menu(texts.render(admin ? KEY + "title-admin" : KEY + "title", target), shape.rows());
        for (int index = 0; index < tabs.size(); index++) {
            String id = tabs.get(index);
            menu.button(shape.tabSlots().get(index), tab(settings, id, id.equals(current), target,
                    player -> render(player, all, admin, id, 0)));
        }
        List<Entry> onPage = WarpLayout.onPage(shown, now, perPage);
        for (int index = 0; index < onPage.size(); index++) {
            menu.button(shape.warpSlots().get(index), warpButton(viewer, onPage.get(index), admin, manager, target));
        }
        if (shown.isEmpty()) {
            String lore = (admin || manager) && settings.command("setwarp") ? KEY + "empty.lore"
                    : KEY + "empty.lore-short";
            menu.button(shape.empty().slot(), MenuButton.display(ItemBuilder.of(material(shape.empty(),
                            Material.LIGHT_GRAY_DYE))
                    .name(texts.render(KEY + "empty.name", target))
                    .lore(texts.render(lore, target))
                    .build()));
        }
        if (now > 0) {
            menu.button(shape.previous().slot(), click(ItemBuilder.of(material(shape.previous(),
                    Material.ARROW)).name(texts.render("menu.previous", target)).build(),
                    player -> render(player, all, admin, current, now - 1)));
        }
        if (now + 1 < WarpLayout.pages(shown.size(), perPage)) {
            menu.button(shape.next().slot(), click(ItemBuilder.of(material(shape.next(),
                    Material.ARROW)).name(texts.render("menu.next", target)).build(),
                    player -> render(player, all, admin, current, now + 1)));
        }
        menu.button(shape.close().slot(), close(shape.close(), target));
        fill(menu, layout);
        menus.open(viewer, menu);
    }

    private MenuButton tab(WarpSettings settings, String id, boolean selected, Locale target,
                           Consumer<Player> action) {
        Material material;
        Component name;
        if (id.equals(WarpLayout.ALL)) {
            material = known(settings.menu().list().allTab()).orElse(Material.NETHER_STAR);
            name = texts.render(KEY + "tab.all", target);
        } else {
            material = settings.category(id).flatMap(category -> known(category.icon())).orElse(Material.BOOK);
            name = texts.category(id, target);
        }
        ItemStack item = ItemBuilder.of(material)
                .name(name)
                .lore(texts.render(selected ? KEY + "tab.current" : KEY + "tab.click", target))
                .glow(selected)
                .build();
        return selected ? MenuButton.display(item) : click(item, action);
    }

    private MenuButton warpButton(Player viewer, Entry entry, boolean admin, boolean manager, Locale target) {
        Warp warp = entry.warp();
        WarpAccess access = entry.access();
        WarpSettings settings = warps.settings();
        boolean grey = !admin && !access.usable();
        List<Component> lore = new ArrayList<>(texts.description(warp, target));
        if (admin) {
            lore.addAll(details(warp, target));
        } else if (access != WarpAccess.LOCKED) {
            TravelSettings teleport = settings.teleport(warp);
            if (warps.travel().charge(teleport).isPresent()) {
                lore.add(texts.render(KEY + "warp.cost", target,
                        Placeholder.component("cost", texts.cost(teleport, target))));
            }
        }
        lore.add(Component.empty());
        if (admin) {
            lore.add(texts.render(KEY + "warp.edit-click", target));
        } else {
            lore.add(switch (access) {
                case OPEN, HIDDEN -> texts.render(KEY + "warp.click", target);
                case BLOCKED -> texts.render(KEY + "warp.blocked", target,
                        Placeholder.unparsed("world", viewer.getWorld().getName()));
                case LOCKED -> texts.render(KEY + "warp.locked", target);
            });
            if (manager) {
                lore.add(texts.render(KEY + "warp.right-click", target));
            }
        }
        Component name = grey
                ? texts.render(KEY + "warp.name-unavailable", target,
                Placeholder.unparsed("name", texts.plainName(warp)))
                : texts.render(KEY + "warp.name", target, Placeholder.component("name", texts.name(warp)));
        ItemStack icon = ItemBuilder.of(grey ? known(settings.menu().list().unavailable()).orElse(Material.GRAY_DYE)
                        : material(warp.icon()))
                .name(name)
                .lore(lore)
                .build();
        return new MenuButton(icon, context -> {
            Player clicker = context.player();
            if (context.clickType() == ClickType.DOUBLE_CLICK) {
                return;
            }
            if (admin && (context.clickType().isLeftClick() || context.clickType().isRightClick())) {
                edit(clicker, warp, true);
            } else if (!admin && context.clickType().isRightClick() && manager) {
                edit(clicker, warp, false);
            } else if (!admin && context.clickType().isLeftClick() && access != WarpAccess.HIDDEN) {
                if (access == WarpAccess.OPEN) {
                    menus.close(clicker);
                }
                teleports.teleport(clicker, warp.name(), false);
            }
        });
    }

    private List<Component> details(Warp warp, Locale target) {
        WarpSettings settings = warps.settings();
        List<Component> lines = new ArrayList<>();
        lines.add(texts.render(KEY + "warp.server", target,
                Placeholder.component("server", warps.travel().serverName(warp.location().server()))));
        lines.add(texts.render(KEY + "warp.world", target, Placeholder.unparsed("world", warp.location().world())));
        lines.add(texts.render(KEY + "warp.position", target,
                Placeholder.unparsed("x", String.valueOf(warp.location().blockX())),
                Placeholder.unparsed("y", String.valueOf(warp.location().blockY())),
                Placeholder.unparsed("z", String.valueOf(warp.location().blockZ()))));
        lines.add(texts.render(KEY + "warp.category", target,
                Placeholder.component("category", texts.category(warp.category(), target))));
        lines.add(texts.render(KEY + "warp.permission", target,
                Placeholder.component("permission", texts.permission(warp, target))));
        lines.add(texts.render(KEY + "warp.cost", target,
                Placeholder.component("cost", texts.cost(settings.teleport(warp), target))));
        lines.add(rules(warp, "warp.rules", target));
        return lines;
    }

    private Component rules(Warp warp, String key, Locale target) {
        if (warp.rules().isEmpty()) {
            return texts.render(KEY + key + "-general", target);
        }
        WarpRules rules = warp.rules().get();
        return texts.render(KEY + key, target, Placeholder.component("mode", texts.mode(rules.mode(), target)),
                Placeholder.component("places", texts.places(rules, target)));
    }

    private ItemStack preview(Warp warp, Locale target) {
        List<Component> lore = new ArrayList<>(texts.description(warp, target));
        lore.addAll(details(warp, target));
        return ItemBuilder.of(material(warp.icon()))
                .name(texts.render(KEY + "warp.name", target, Placeholder.component("name", texts.name(warp))))
                .lore(lore)
                .build();
    }

    public void edit(Player viewer, Warp warp, boolean admin) {
        if (!editor.manages(viewer)) {
            return;
        }
        Locale target = texts.language(viewer);
        WarpSettings settings = warps.settings();
        WarpMenuLayout layout = settings.menu();
        WarpMenuLayout.EditMenu shape = layout.edit();
        TagResolver name = Placeholder.unparsed("warp", warp.name());
        Menu menu = new Menu(texts.render(KEY + "edit.title", target, name), shape.rows());
        menu.button(shape.preview(), MenuButton.display(preview(warp, target)));
        menu.button(shape.icon().slot(), click(action(shape.icon(), Material.ITEM_FRAME, "icon", target,
                List.of()), player -> change(player, warp, admin, new WarpCommandParser.Icon(Optional.empty()))));
        menu.button(shape.category().slot(), new MenuButton(action(shape.category(), Material.BOOKSHELF, "category",
                target, List.of(Placeholder.component("category", texts.category(warp.category(), target)))),
                context -> {
                    if (context.clickType() == ClickType.DOUBLE_CLICK) {
                        return;
                    }
                    List<String> options = new ArrayList<>(List.of(WarpLayout.ALL));
                    options.addAll(warps.settings().categoryIds());
                    String next = WarpLayout.cycle(options, warp.category(), context.clickType().isRightClick()
                            ? -1 : 1);
                    change(context.player(), warp, admin, new WarpCommandParser.Category(next.isEmpty()
                            ? Optional.empty() : Optional.of(next)));
                }));
        menu.button(shape.name().slot(), click(action(shape.name(), Material.NAME_TAG, "name", target,
                List.of(Placeholder.component("name", texts.name(warp)))), player -> ask(player, warp, admin, "name")));
        menu.button(shape.description().slot(), click(action(shape.description(), Material.WRITABLE_BOOK,
                "description", target, List.of()), player -> ask(player, warp, admin, "description")));
        menu.button(shape.permission().slot(), click(action(shape.permission(), Material.TRIPWIRE_HOOK,
                "permission", target, List.of(Placeholder.component("permission", texts.permission(warp, target)))),
                player -> ask(player, warp, admin, "permission")));
        menu.button(shape.cost().slot(), click(action(shape.cost(), Material.GOLD_INGOT, "cost", target,
                List.of(Placeholder.component("cost", texts.cost(settings.teleport(warp), target)))),
                player -> ask(player, warp, admin, "cost")));
        menu.button(shape.rules().slot(), new MenuButton(rulesItem(shape.rules(), warp, target), context -> {
            if (context.clickType() == ClickType.DOUBLE_CLICK) {
                return;
            }
            WarpRules own = warps.settings().ownRules(warp);
            if (context.clickType().isShiftClick()) {
                change(context.player(), warp, admin, new WarpCommandParser.RulesDefault());
            } else if (context.clickType().isRightClick()) {
                change(context.player(), warp, admin, new WarpCommandParser.RulesMode(
                        own.mode() == WarpRules.Mode.WHITELIST ? WarpRules.Mode.BLACKLIST : WarpRules.Mode.WHITELIST));
            } else if (context.clickType().isLeftClick()) {
                askPlace(context.player(), warp, admin);
            }
        }));
        menu.button(shape.rename().slot(), click(action(shape.rename(), Material.ANVIL, "rename", target,
                List.of()), player -> askName(player, warp, admin)));
        if (WarpLayout.shown("move", settings::command)) {
            menu.button(shape.move().slot(), click(action(shape.move(), Material.ENDER_PEARL, "move", target,
                    List.of()), player -> editor.relocate(player, warp.name(), moved -> edit(player, moved, admin))));
        }
        if (WarpLayout.shown("delete", settings::command)) {
            menu.button(shape.delete().slot(), click(action(shape.delete(), Material.BARRIER, "delete", target,
                    List.of()), player -> confirmDelete(player, warp, admin)));
        }
        menu.button(shape.back().slot(), click(ItemBuilder.of(material(shape.back(), Material.ARROW))
                .name(texts.render("menu.back", target)).build(), player -> open(player, admin)));
        menu.button(shape.close().slot(), close(shape.close(), target));
        fill(menu, layout);
        menus.open(viewer, menu);
    }

    private ItemStack action(MenuYaml.Button button, Material fallback, String key, Locale target,
                             List<TagResolver> values) {
        List<Component> lore = new ArrayList<>();
        lore.add(texts.render(KEY + "edit." + key + ".lore", target, values.toArray(TagResolver[]::new)));
        if (HINTED.contains(key)) {
            lore.add(texts.render(KEY + "edit." + key + ".hint", target));
        }
        return ItemBuilder.of(material(button, fallback))
                .name(texts.render(KEY + "edit." + key + ".name", target))
                .lore(lore)
                .build();
    }

    private ItemStack rulesItem(MenuYaml.Button button, Warp warp, Locale target) {
        List<Component> lore = new ArrayList<>();
        lore.add(rules(warp, "edit.rules.now", target));
        lore.add(Component.empty());
        lore.add(texts.render(KEY + "edit.rules.click", target));
        lore.add(texts.render(KEY + "edit.rules.right-click", target));
        if (warp.rules().isPresent()) {
            lore.add(texts.render(KEY + "edit.rules.shift-click", target));
        }
        return ItemBuilder.of(material(button, Material.MAP))
                .name(texts.render(KEY + "edit.rules.name", target))
                .lore(lore)
                .build();
    }

    private void change(Player viewer, Warp warp, boolean admin, WarpCommandParser.Change change) {
        editor.apply(viewer, warp.name(), change, after -> edit(viewer, after, admin));
    }

    private void ask(Player viewer, Warp warp, boolean admin, String field) {
        menus.close(viewer);
        texts.send(viewer, "warps.prompt." + field, Placeholder.unparsed("warp", warp.name()),
                Placeholder.unparsed("cancel", prompt.cancelWord(viewer)));
        prompt.ask(viewer, answer -> {
            String[] values = field.equals("name") || field.equals("description") ? new String[] {answer}
                    : answer.strip().split("\\s+");
            WarpCommandParser.Result parsed = WarpCommandParser.change(warp.name(), field, values);
            if (parsed instanceof WarpCommandParser.Usage) {
                parsed = new WarpCommandParser.BadValue(field.equals("cost") ? WarpCommandParser.Bad.AMOUNT
                        : WarpCommandParser.Bad.PERMISSION, answer);
            }
            editor.handle(viewer, parsed, after -> edit(viewer, after, admin));
        });
    }

    private void askName(Player viewer, Warp warp, boolean admin) {
        menus.close(viewer);
        texts.send(viewer, "warps.prompt.rename", Placeholder.unparsed("warp", warp.name()),
                Placeholder.unparsed("cancel", prompt.cancelWord(viewer)));
        prompt.ask(viewer, answer -> {
            WarpCommandParser.Result parsed = WarpCommandParser.change(warp.name(), "rename",
                    answer.strip().split("\\s+"));
            if (parsed instanceof WarpCommandParser.Usage) {
                parsed = new WarpCommandParser.BadName(answer);
            }
            editor.handle(viewer, parsed, after -> edit(viewer, after, admin));
        });
    }

    private void askPlace(Player viewer, Warp warp, boolean admin) {
        menus.close(viewer);
        texts.send(viewer, "warps.prompt.rules", Placeholder.unparsed("warp", warp.name()),
                Placeholder.unparsed("cancel", prompt.cancelWord(viewer)));
        prompt.ask(viewer, answer -> {
            WarpRules own = warps.settings().ownRules(warp);
            Optional<String> listed = WarpRules.normalize(answer).filter(own::contains);
            if (listed.isPresent()) {
                change(viewer, warp, admin, new WarpCommandParser.RulesRemove(listed.get()));
                return;
            }
            Optional<String> place = WarpCommandParser.place(answer);
            if (place.isEmpty()) {
                texts.send(viewer, "warps.edit.bad-place", Placeholder.unparsed("value", answer));
                return;
            }
            change(viewer, warp, admin, new WarpCommandParser.RulesAdd(place.get()));
        });
    }

    private void confirmDelete(Player viewer, Warp warp, boolean admin) {
        Locale target = texts.language(viewer);
        WarpMenuLayout layout = warps.settings().menu();
        WarpMenuLayout.ConfirmMenu shape = layout.confirm();
        TagResolver name = Placeholder.unparsed("warp", warp.name());
        Menu menu = new Menu(texts.render(KEY + "delete.title", target, name), shape.rows());
        menu.button(shape.confirm().slot(), click(ItemBuilder.of(material(shape.confirm(), Material.LIME_DYE))
                .name(texts.render(KEY + "delete.confirm", target, name))
                .build(), player -> editor.delete(player, warp.name(), () -> open(player, admin))));
        menu.button(shape.preview(), MenuButton.display(preview(warp, target)));
        menu.button(shape.cancel().slot(), click(ItemBuilder.of(material(shape.cancel(), Material.RED_DYE))
                .name(texts.render(KEY + "delete.cancel", target)).build(), player -> edit(player, warp, admin)));
        fill(menu, layout);
        menus.open(viewer, menu);
    }

    private static MenuButton click(ItemStack item, Consumer<Player> action) {
        return new MenuButton(item, context -> {
            if (context.clickType() != ClickType.DOUBLE_CLICK) {
                action.accept(context.player());
            }
        });
    }

    private MenuButton close(MenuYaml.Button button, Locale target) {
        return MenuButton.of(ItemBuilder.of(material(button, Material.BARRIER))
                .name(texts.render("menu.close", target)).build(), menus::close);
    }

    private static void fill(Menu menu, WarpMenuLayout layout) {
        if (layout.filled()) {
            menu.fill(ItemBuilder.of(known(layout.filler()).orElse(Material.BLACK_STAINED_GLASS_PANE))
                    .name(Component.space()).build());
        }
    }

    private static Material material(MenuYaml.Button button, Material fallback) {
        return known(button.material()).orElse(fallback);
    }

    private Material material(String icon) {
        return known(icon).or(() -> known(warps.settings().defaultIcon())).orElse(Material.ENDER_EYE);
    }

    static List<String> unknownMaterials(WarpSettings settings) {
        List<String> problems = new ArrayList<>();
        for (String name : settings.menu().materials()) {
            if (known(name).isEmpty()) {
                problems.add("menu material " + name + " is no item of this server, the default item shows");
            }
        }
        for (WarpCategory category : settings.categories()) {
            if (known(category.icon()).isEmpty()) {
                problems.add("categories." + category.id() + ".icon " + category.icon()
                        + " is no item of this server, BOOK shows");
            }
        }
        if (known(settings.defaultIcon()).isEmpty()) {
            problems.add("default-icon " + settings.defaultIcon() + " is no item of this server, ENDER_EYE shows");
        }
        return problems;
    }

    static Optional<Material> known(String icon) {
        if (icon == null || icon.isBlank()) {
            return Optional.empty();
        }
        Material material = Material.matchMaterial(icon);
        return material != null && material.isItem() && !material.isAir() ? Optional.of(material) : Optional.empty();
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
