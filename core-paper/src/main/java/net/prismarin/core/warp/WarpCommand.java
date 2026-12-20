package net.prismarin.core.warp;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.economy.EconomyService;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.api.server.ServerGroup;
import net.prismarin.api.warp.Warp;
import net.prismarin.api.warp.WarpRules;
import net.prismarin.api.warp.WarpService;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.essentials.EssentialsSupport;
import net.prismarin.core.travel.TravelService;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

@Singleton
public final class WarpCommand implements TabExecutor {

    private final PrismarinCorePlugin plugin;
    private final PaperWarps warps;
    private final WarpMenu menu;
    private final WarpEditor editor;
    private final WarpTexts texts;
    private final EconomyService economy;
    private final ServerDirectory directory;
    private final DeleteConfirmations confirmations = new DeleteConfirmations(Clock.systemUTC());

    @Inject
    public WarpCommand(PrismarinCorePlugin plugin, PaperWarps warps, WarpMenu menu, WarpEditor editor,
                       WarpTexts texts, EconomyService economy, ServerDirectory directory) {
        this.plugin = plugin;
        this.warps = warps;
        this.menu = menu;
        this.editor = editor;
        this.texts = texts;
        this.economy = economy;
        this.directory = directory;
    }

    static String retry(WarpSettings settings, Warp warp) {
        return settings.command("warp") ? "/warp " + warp.name() + " " + TravelService.UNSAFE_FLAG : null;
    }

    public void stop() {
        confirmations.clear();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "warp" -> {
                if (args.length > 0 && args[0].equalsIgnoreCase(WarpCommandParser.EDIT)
                        && !sender.hasPermission(WarpService.PERMISSION_MANAGE)) {
                    texts.send(sender, "general.no-permission");
                    return true;
                }
                warp(sender, WarpCommandParser.warp(args));
            }
            case "warps" -> warp(sender, WarpCommandParser.warps(args));
            case "setwarp" -> setwarp(sender, WarpCommandParser.setwarp(args));
            case "delwarp" -> delwarp(sender, WarpCommandParser.delwarp(args));
            default -> {
                return false;
            }
        }
        return true;
    }

    private void warp(CommandSender sender, WarpCommandParser.Result parsed) {
        switch (parsed) {
            case WarpCommandParser.Menu ignored -> {
                if (sender instanceof Player player) {
                    menu.open(player, false);
                } else {
                    texts.send(sender, "general.players-only");
                }
            }
            case WarpCommandParser.Teleport teleport -> {
                if (sender instanceof Player player) {
                    teleport(player, teleport);
                } else {
                    texts.send(sender, "general.players-only");
                }
            }
            case WarpCommandParser.AdminMenu ignored -> {
                if (sender instanceof Player player) {
                    menu.open(player, true);
                } else {
                    texts.send(sender, "warps.usage.edit");
                }
            }
            case WarpCommandParser.EditMenu edit -> {
                if (sender instanceof Player player) {
                    menu.openEdit(player, edit.name());
                } else {
                    texts.send(sender, "warps.usage.edit");
                }
            }
            default -> editor.handle(sender, parsed, warp -> {
            });
        }
    }

    private void teleport(Player player, WarpCommandParser.Teleport teleport) {
        warps.warp(teleport.name()).whenComplete((found, error) -> main(player, error, () -> {
            if (found.isEmpty() || warps.access(player, found.get()) == WarpAccess.HIDDEN) {
                texts.send(player, "warps.not-found", Placeholder.unparsed("warp", teleport.name()));
                return;
            }
            Warp warp = found.get();
            if (!warps.permitted(player, warp)) {
                texts.send(player, "warps.locked", Placeholder.unparsed("warp", warp.name()));
                return;
            }
            warps.teleport(player, warp, teleport.unsafe(), retry(warps.settings(), warp));
        }));
    }

    private void setwarp(CommandSender sender, WarpCommandParser.Result parsed) {
        if (!(sender instanceof Player player)) {
            texts.send(sender, "general.players-only");
            return;
        }
        switch (parsed) {
            case WarpCommandParser.Create create -> editor.move(player, create.name(), warp -> {
            });
            case WarpCommandParser.Reserved reserved -> texts.send(player, "warps.reserved",
                    Placeholder.unparsed("warp", reserved.name()));
            case WarpCommandParser.BadName bad -> texts.send(player, "warps.invalid-name",
                    Placeholder.unparsed("warp", bad.name()));
            default -> texts.send(player, "warps.usage.setwarp");
        }
    }

    private void delwarp(CommandSender sender, WarpCommandParser.Result parsed) {
        switch (parsed) {
            case WarpCommandParser.Delete delete -> {
                if (!(sender instanceof Player player)) {
                    editor.delete(sender, delete.name(), () -> {
                    });
                } else if (delete.confirmed()) {
                    if (confirmations.confirm(player.getUniqueId(), delete.name())) {
                        editor.delete(player, delete.name(), () -> {
                        });
                    } else {
                        texts.send(player, "warps.delete.expired", Placeholder.unparsed("warp", delete.name()));
                    }
                } else {
                    ask(player, delete.name());
                }
            }
            case WarpCommandParser.BadName bad -> texts.send(sender, "warps.invalid-name",
                    Placeholder.unparsed("warp", bad.name()));
            default -> texts.send(sender, "warps.usage.delwarp");
        }
    }

    private void ask(Player player, String name) {
        warps.warp(name).whenComplete((found, error) -> main(player, error, () -> {
            if (found.isEmpty()) {
                texts.send(player, "warps.not-found", Placeholder.unparsed("warp", name));
                return;
            }
            confirmations.ask(player.getUniqueId(), name);
            Locale target = texts.language(player);
            Component button = texts.render("warps.delete.button", target)
                    .clickEvent(ClickEvent.runCommand("/delwarp " + name + " " + DeleteConfirmations.FLAG))
                    .hoverEvent(HoverEvent.showText(texts.render("warps.delete.hover", target,
                            Placeholder.unparsed("warp", name))));
            player.sendMessage(texts.render("warps.delete.question", target, Placeholder.unparsed("warp", name))
                    .append(Component.space()).append(button));
        }));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        boolean manage = sender.hasPermission(WarpService.PERMISSION_MANAGE);
        String input = args.length == 0 ? "" : args[args.length - 1];
        return switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "setwarp", "delwarp" -> args.length == 1 && manage ? filter(names(sender, true), input) : List.of();
            case "warp" -> {
                if (args.length == 1) {
                    List<String> options = new ArrayList<>(names(sender, false));
                    if (manage) {
                        options.add(WarpCommandParser.EDIT);
                    }
                    yield filter(options, input);
                }
                if (manage && args[0].equalsIgnoreCase(WarpCommandParser.EDIT)) {
                    yield filter(edit(sender, Arrays.copyOfRange(args, 1, args.length)), input);
                }
                yield List.of();
            }
            default -> List.of();
        };
    }

    private List<String> edit(CommandSender sender, String[] args) {
        if (args.length == 1) {
            return names(sender, true);
        }
        if (args.length == 2) {
            return WarpCommandParser.FIELDS;
        }
        Optional<Warp> warp = warps.cached(args[0]);
        String field = args[1].toLowerCase(Locale.ROOT);
        if (args.length == 3) {
            return switch (field) {
                case "icon" -> icons(args[2]);
                case "category" -> with(warps.settings().categoryIds(), WarpCommandParser.NONE);
                case "permission" -> warp.filter(Warp::restricted)
                        .map(found -> List.of(found.permission(), WarpCommandParser.NONE))
                        .orElse(List.of(WarpCommandParser.NONE));
                case "cost" -> List.of(WarpCommandParser.DEFAULT, "0");
                case "rules" -> WarpCommandParser.RULE_ACTIONS;
                default -> List.of();
            };
        }
        if (args.length == 4 && field.equals("cost")) {
            return economy.enabled() ? economy.currencies().stream().map(Currency::id).toList() : List.of();
        }
        if (args.length == 4 && field.equals("rules")) {
            return switch (args[2].toLowerCase(Locale.ROOT)) {
                case "mode" -> Arrays.stream(WarpRules.Mode.values()).map(WarpRules.Mode::id).toList();
                case "add" -> places();
                case "remove" -> warp.map(found -> warps.settings().ownRules(found).places()).orElse(List.of());
                default -> List.of();
            };
        }
        return List.of();
    }

    private List<String> names(CommandSender sender, boolean all) {
        List<String> names = new ArrayList<>();
        for (Warp warp : warps.cached()) {
            if (all || !(sender instanceof Player player) || warps.permitted(player, warp)) {
                names.add(warp.name());
            }
        }
        return names;
    }

    private List<String> places() {
        List<String> places = new ArrayList<>(List.of("*", "*/"));
        directory.groups().stream().map(ServerGroup::name).forEach(group -> places.add("group:" + group));
        directory.servers().stream().map(NetworkServer::group).forEach(group -> places.add("group:" + group));
        directory.servers().stream().map(NetworkServer::name).forEach(places::add);
        plugin.getServer().getWorlds().stream().map(World::getName).forEach(world -> places.add("*/" + world));
        return places.stream().map(place -> place.toLowerCase(Locale.ROOT)).distinct().toList();
    }

    private static List<String> icons(String input) {
        List<String> icons = new ArrayList<>(List.of(WarpCommandParser.HAND));
        if (input.isEmpty()) {
            return icons;
        }
        String prefix = input.toLowerCase(Locale.ROOT);
        Arrays.stream(Material.values())
                .filter(material -> material.isItem() && !material.isAir() && !material.name().startsWith("LEGACY_"))
                .map(material -> material.name().toLowerCase(Locale.ROOT))
                .filter(name -> name.startsWith(prefix))
                .limit(100)
                .forEach(icons::add);
        return icons;
    }

    private static List<String> with(List<String> values, String extra) {
        List<String> options = new ArrayList<>(values);
        options.add(extra);
        return options;
    }

    private static List<String> filter(List<String> options, String input) {
        return EssentialsSupport.filter(options, input);
    }

    private void main(CommandSender sender, Throwable error, Runnable task) {
        if (!plugin.isEnabled()) {
            return;
        }
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (sender instanceof Player player && !player.isOnline()) {
                return;
            }
            if (error != null) {
                plugin.getLogger().warning("A warp command failed: " + error);
                texts.send(sender, "warps.failed");
                return;
            }
            task.run();
        });
    }
}
