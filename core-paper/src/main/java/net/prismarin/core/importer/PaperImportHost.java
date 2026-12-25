// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.api.LobbySpawnProvider;
import net.prismarin.core.spawn.LobbySpawnRegistry;
import org.bukkit.World;

@Singleton
public final class PaperImportHost implements ImportHost {

    private final PrismarinCorePlugin plugin;
    private final LobbySpawnRegistry lobbies;

    @Inject
    public PaperImportHost(PrismarinCorePlugin plugin, LobbySpawnRegistry lobbies) {
        this.plugin = plugin;
        this.lobbies = lobbies;
    }

    @Override
    public Path pluginsFolder() {
        return dataFolder().toAbsolutePath().getParent();
    }

    @Override
    public Path dataFolder() {
        return plugin.getDataFolder().toPath();
    }

    @Override
    public Logger logger() {
        return plugin.getLogger();
    }

    @Override
    public ImportWorlds worlds() {
        List<World> worlds = plugin.getServer().getWorlds();
        Optional<LobbySpawnProvider> lobby = lobbies.provider();
        Set<String> lobbyWorlds = worlds.stream()
                .filter(world -> lobby.filter(provider -> provider.handles(world)).isPresent())
                .map(World::getName)
                .collect(Collectors.toSet());
        return new ImportWorlds(worlds.stream().map(world -> new ImportWorlds.Loaded(world.getUID(),
                world.getName())).toList(), lobby.isPresent(), lobbyWorlds);
    }

    @Override
    public boolean installed(String name) {
        return plugin.installed(name);
    }

    @Override
    public void imported() {
        if (plugin.isEnabled()) {
            plugin.getServer().getScheduler().runTask(plugin, plugin::refreshImported);
        }
    }
}
