// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.home;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.home.Home;
import net.prismarin.api.home.HomeService;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.essentials.EssentialsSupport;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.core.travel.TravelService;
import net.prismarin.core.vanish.VanishService;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.text.Numbers;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

@Singleton
public final class HomeCommand implements TabExecutor {

    private final PrismarinCorePlugin plugin;
    private final PaperHomes homes;
    private final HomeMenu menu;
    private final LocaleService locale;
    private final ProfileService profiles;
    private final VanishService vanish;
    private final CoreConfig config;

    private record Target(UUID uuid, String name, boolean self) {
    }

    @Inject
    public HomeCommand(PrismarinCorePlugin plugin, PaperHomes homes, HomeMenu menu, LocaleService locale,
                       ProfileService profiles, VanishService vanish, CoreConfig config) {
        this.plugin = plugin;
        this.homes = homes;
        this.menu = menu;
        this.locale = locale;
        this.profiles = profiles;
        this.vanish = vanish;
        this.config = config;
    }

    static String retry(HomeSettings settings, HomeMenu.Owner owner, Home home) {
        if (!settings.command("home")) {
            return null;
        }
        return TravelService.command("home") + " " + (owner.self() ? "" : owner.name() + ":") + home.name() + " "
                + TravelService.UNSAFE_FLAG;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "home" -> home(sender, HomeCommandParser.home(args));
            case "sethome" -> sethome(sender, HomeCommandParser.sethome(args));
            case "delhome" -> delhome(sender, HomeCommandParser.delhome(args));
            case "homes" -> list(sender, HomeCommandParser.homes(args));
            default -> {
                return false;
            }
        }
        return true;
    }

    private void home(CommandSender sender, HomeCommandParser.Result parsed) {
        if (!(sender instanceof Player player)) {
            send(sender, "general.players-only");
            return;
        }
        switch (parsed) {
            case HomeCommandParser.Self self -> homes.homes(player.getUniqueId()).whenComplete((list, error) ->
                    main(player, error, () -> teleportOwn(player, list, self)));
            case HomeCommandParser.Other other -> resolve(player, other.player(), target -> homes.homes(target.uuid())
                    .whenComplete((list, error) -> main(player, error, () -> {
                        Optional<Home> found = list.stream().filter(home -> home.named(other.name().orElseThrow()))
                                .findFirst();
                        if (found.isEmpty()) {
                            notFound(player, target, other.name().orElseThrow());
                            return;
                        }
                        HomeMenu.Owner owner = new HomeMenu.Owner(target.uuid(), target.name(), target.self());
                        homes.teleport(player, found.get(), owner, other.unsafe(),
                                retry(homes.settings(), owner, found.get()));
                    })));
            case HomeCommandParser.BadName bad -> send(player, "homes.invalid-name",
                    Placeholder.unparsed("home", bad.name()));
            case HomeCommandParser.BadPlayer bad -> send(player, "general.player-not-found",
                    Placeholder.unparsed("player", bad.player()));
            case HomeCommandParser.Usage ignored -> send(player, "homes.usage.home");
        }
    }

    private void teleportOwn(Player player, List<Home> list, HomeCommandParser.Self self) {
        HomeMenu.Owner owner = HomeMenu.self(player);
        if (self.name().isEmpty()) {
            if (list.isEmpty()) {
                send(player, HomeLayout.noneKey(homes.settings().command("sethome"), homes.maySetHere(player)));
            } else if (list.size() == 1) {
                homes.teleport(player, list.getFirst(), owner, self.unsafe(),
                        retry(homes.settings(), owner, list.getFirst()));
            } else {
                menu.show(player, owner, list);
            }
            return;
        }
        String name = self.name().get();
        Optional<Home> found = list.stream().filter(home -> home.named(name)).findFirst();
        if (found.isEmpty()) {
            send(player, "homes.not-found", Placeholder.unparsed("home", name));
            return;
        }
        homes.teleport(player, found.get(), owner, self.unsafe(), retry(homes.settings(), owner, found.get()));
    }

    private void sethome(CommandSender sender, HomeCommandParser.Result parsed) {
        if (!(sender instanceof Player player)) {
            send(sender, "general.players-only");
            return;
        }
        switch (parsed) {
            case HomeCommandParser.Self self -> {
                if (!homes.maySetHere(player)) {
                    send(player, "homes.set-blocked");
                    return;
                }
                String name = self.name().orElse(Home.DEFAULT_NAME);
                int limit = homes.limit(player);
                homes.set(player.getUniqueId(), new Home(name, homes.here(player), ""), limit)
                        .whenComplete((result, error) -> main(player, error, () -> {
                            switch (result) {
                                case CREATED -> send(player, "homes.set", Placeholder.unparsed("home", name));
                                case REPLACED -> send(player, "homes.moved", Placeholder.unparsed("home", name));
                                case LIMIT_REACHED -> send(player, homes.settings().command("delhome")
                                                ? "homes.limit" : "homes.limit-short",
                                        Placeholder.unparsed("limit", Numbers.format(limit, language(player))));
                                case CANCELLED -> {
                                }
                            }
                        }));
            }
            case HomeCommandParser.BadName bad -> send(player, "homes.invalid-name",
                    Placeholder.unparsed("home", bad.name()));
            case HomeCommandParser.Other ignored -> send(player, "homes.usage.sethome");
            case HomeCommandParser.BadPlayer ignored -> send(player, "homes.usage.sethome");
            case HomeCommandParser.Usage ignored -> send(player, "homes.usage.sethome");
        }
    }

    private void delhome(CommandSender sender, HomeCommandParser.Result parsed) {
        switch (parsed) {
            case HomeCommandParser.Self self -> {
                if (!(sender instanceof Player player)) {
                    send(sender, "general.players-only");
                    return;
                }
                deleteFrom(sender, new Target(player.getUniqueId(), player.getName(), true), self.name().orElseThrow());
            }
            case HomeCommandParser.Other other -> resolve(sender, other.player(),
                    target -> deleteFrom(sender, target, other.name().orElseThrow()));
            case HomeCommandParser.BadName bad -> send(sender, "homes.invalid-name",
                    Placeholder.unparsed("home", bad.name()));
            case HomeCommandParser.BadPlayer bad -> send(sender, "general.player-not-found",
                    Placeholder.unparsed("player", bad.player()));
            case HomeCommandParser.Usage ignored -> send(sender, "homes.usage.delhome");
        }
    }

    private void deleteFrom(CommandSender sender, Target target, String name) {
        homes.delete(target.uuid(), name).whenComplete((deleted, error) -> main(sender, error, () -> {
            if (!deleted) {
                notFound(sender, target, name);
            } else if (target.self()) {
                send(sender, "homes.deleted", Placeholder.unparsed("home", name));
            } else {
                send(sender, "homes.deleted-other", Placeholder.unparsed("home", name),
                        Placeholder.unparsed("player", target.name()));
            }
        }));
    }

    private void list(CommandSender sender, HomeCommandParser.Result parsed) {
        if (!(sender instanceof Player player)) {
            send(sender, "general.players-only");
            return;
        }
        switch (parsed) {
            case HomeCommandParser.Self ignored -> menu.open(player, HomeMenu.self(player), 0);
            case HomeCommandParser.Other other -> resolve(player, other.player(), target -> menu.open(player,
                    new HomeMenu.Owner(target.uuid(), target.name(), target.self()), 0));
            case HomeCommandParser.BadPlayer bad -> send(player, "general.player-not-found",
                    Placeholder.unparsed("player", bad.player()));
            case HomeCommandParser.BadName ignored -> send(player, "homes.usage.homes");
            case HomeCommandParser.Usage ignored -> send(player, "homes.usage.homes");
        }
    }

    private void resolve(CommandSender sender, String name, Consumer<Target> action) {
        if (!sender.hasPermission(HomeService.PERMISSION_OTHERS)) {
            send(sender, "general.no-permission");
            return;
        }
        Player online = plugin.getServer().getPlayerExact(name);
        if (online != null) {
            action.accept(target(sender, online.getUniqueId(), online.getName()));
            return;
        }
        profiles.lookup(name).thenCompose(uuid -> uuid.isEmpty()
                        ? CompletableFuture.completedFuture(Optional.<Target>empty())
                        : profiles.find(uuid.get()).thenApply(profile -> Optional.of(target(sender, uuid.get(),
                        profile.map(found -> found.getName()).orElse(name)))))
                .whenComplete((target, error) -> main(sender, error, () -> {
                    if (target.isEmpty()) {
                        send(sender, "general.player-not-found", Placeholder.unparsed("player", name));
                        return;
                    }
                    action.accept(target.get());
                }));
    }

    private static Target target(CommandSender sender, UUID uuid, String name) {
        boolean self = sender instanceof Player player && player.getUniqueId().equals(uuid);
        return new Target(uuid, name, self);
    }

    private void notFound(CommandSender sender, Target target, String name) {
        if (target.self()) {
            send(sender, "homes.not-found", Placeholder.unparsed("home", name));
        } else {
            send(sender, "homes.not-found-other", Placeholder.unparsed("home", name),
                    Placeholder.unparsed("player", target.name()));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) {
            return List.of();
        }
        String input = args[0];
        String name = command.getName().toLowerCase(Locale.ROOT);
        boolean others = sender.hasPermission(HomeService.PERMISSION_OTHERS);
        List<String> options = new ArrayList<>();
        if (name.equals("homes")) {
            return others ? EssentialsSupport.filter(visibleNames(sender), input) : List.of();
        }
        int colon = input.indexOf(':');
        if (colon >= 0) {
            if (!others || name.equals("sethome")) {
                return List.of();
            }
            Player target = plugin.getServer().getPlayerExact(input.substring(0, colon));
            if (target == null || !canSee(sender, target)) {
                return List.of();
            }
            String prefix = input.substring(0, colon + 1);
            homes.cachedNames(target.getUniqueId()).forEach(home -> options.add(prefix + home));
            return EssentialsSupport.filter(options, input);
        }
        if (sender instanceof Player player) {
            options.addAll(homes.cachedNames(player.getUniqueId()));
        }
        if (others && !name.equals("sethome") && !input.isEmpty()) {
            visibleNames(sender).forEach(player -> options.add(player + ":"));
        }
        return EssentialsSupport.filter(options, input);
    }

    private List<String> visibleNames(CommandSender sender) {
        return plugin.getServer().getOnlinePlayers().stream()
                .filter(player -> canSee(sender, player))
                .map(Player::getName)
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }

    private boolean canSee(CommandSender sender, Player target) {
        return !(sender instanceof Player viewer) || vanish.canSee(viewer, target);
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
                plugin.getLogger().warning("A home command failed: " + error);
                send(sender, "homes.failed");
                return;
            }
            task.run();
        });
    }

    private void send(CommandSender sender, String key, TagResolver... values) {
        sender.sendMessage(locale.render(key, language(sender), values));
    }

    private Locale language(CommandSender sender) {
        return sender instanceof Player player ? PlayerLocales.of(player, profiles)
                : Locale.forLanguageTag(config.defaultLocale());
    }
}
