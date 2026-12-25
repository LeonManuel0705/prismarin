// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.spawn;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.spawn.SpawnService;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.api.LobbySpawnProvider;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.shared.config.CoreConfig;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

@Singleton
public final class SpawnCommand implements TabExecutor {

    public static final String LOBBY_PERMISSION = "prismarin.lobby.setspawn";

    private final PrismarinCorePlugin plugin;
    private final PaperSpawns spawns;
    private final LocaleService locale;
    private final ProfileService profiles;
    private final CoreConfig config;

    @Inject
    public SpawnCommand(PrismarinCorePlugin plugin, PaperSpawns spawns, LocaleService locale, ProfileService profiles,
                        CoreConfig config) {
        this.plugin = plugin;
        this.spawns = spawns;
        this.locale = locale;
        this.profiles = profiles;
        this.config = config;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            send(sender, "general.players-only");
            return true;
        }
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "spawn" -> spawn(player, args);
            case "setspawn" -> setspawn(player, args);
            default -> {
                return false;
            }
        }
        return true;
    }

    private void spawn(Player player, String[] args) {
        switch (SpawnArguments.spawn(args)) {
            case TELEPORT -> spawns.teleport(player, false, spawns.retry());
            case TELEPORT_UNSAFE -> spawns.teleport(player, true, spawns.retry());
            default -> send(player, "spawn.usage.spawn");
        }
    }

    private void setspawn(Player player, String[] args) {
        Optional<LobbySpawnProvider> lobby = spawns.lobby(player.getWorld());
        if (lobby.isPresent()) {
            lobby.get().setSpawn(player, args);
            return;
        }
        if (!player.hasPermission(SpawnService.PERMISSION_SET)) {
            send(player, "general.no-permission");
            return;
        }
        String world = player.getWorld().getName();
        switch (SpawnArguments.setspawn(args)) {
            case SET -> {
                NetworkLocation spawn = spawns.here(player);
                spawns.set(spawn).whenComplete((unused, error) -> main(player, error, () -> send(player, "spawn.set",
                        Placeholder.unparsed("world", world),
                        Placeholder.unparsed("x", SpawnArguments.coordinate(spawn.x())),
                        Placeholder.unparsed("y", SpawnArguments.coordinate(spawn.y())),
                        Placeholder.unparsed("z", SpawnArguments.coordinate(spawn.z())))));
            }
            case CLEAR -> spawns.clear(spawns.serverId(), world).whenComplete((removed, error) ->
                    main(player, error, () -> send(player, Boolean.TRUE.equals(removed) ? "spawn.cleared"
                            : "spawn.none", Placeholder.unparsed("world", world))));
            default -> send(player, "spawn.usage.setspawn");
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player player) || !command.getName().equalsIgnoreCase("setspawn")) {
            return List.of();
        }
        Optional<LobbySpawnProvider> lobby = spawns.lobby(player.getWorld());
        if (lobby.isPresent()) {
            return lobby.get().setSpawnSuggestions(player, args);
        }
        return player.hasPermission(SpawnService.PERMISSION_SET) ? SpawnArguments.setspawnSuggestions(args)
                : List.of();
    }

    private void main(Player player, Throwable error, Runnable task) {
        if (!plugin.isEnabled()) {
            return;
        }
        Runnable guarded = () -> {
            if (!player.isOnline()) {
                return;
            }
            if (error != null) {
                plugin.getLogger().warning("A spawn command failed: " + error);
                send(player, "spawn.failed");
                return;
            }
            task.run();
        };
        if (plugin.getServer().isPrimaryThread()) {
            guarded.run();
        } else {
            plugin.getServer().getScheduler().runTask(plugin, guarded);
        }
    }

    private void send(CommandSender sender, String key, TagResolver... values) {
        sender.sendMessage(locale.render(key, language(sender), values));
    }

    private Locale language(CommandSender sender) {
        return sender instanceof Player player ? PlayerLocales.of(player, profiles)
                : Locale.forLanguageTag(config.defaultLocale());
    }
}
