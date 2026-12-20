package net.prismarin.lobby.world;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.List;
import java.util.Optional;
import net.prismarin.core.api.LobbySpawnProvider;
import net.prismarin.lobby.command.SetSpawnCommand;
import net.prismarin.lobby.network.LobbyDirectory;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

@Singleton
public final class LobbySpawns implements LobbySpawnProvider {

    private final LobbyWorlds worlds;
    private final LobbyDirectory lobbies;
    private final SetSpawnCommand setSpawn;

    @Inject
    public LobbySpawns(LobbyWorlds worlds, LobbyDirectory lobbies, SetSpawnCommand setSpawn) {
        this.worlds = worlds;
        this.lobbies = lobbies;
        this.setSpawn = setSpawn;
    }

    @Override
    public boolean handles(World world) {
        return worlds.isLobbyWorld(world);
    }

    @Override
    public Optional<Location> spawn(Player player, World world) {
        return SpawnFallback.choose(worlds.spawn(world), () -> lobbies.defaultSpawn(player));
    }

    @Override
    public void setSpawn(Player player, String[] args) {
        setSpawn.run(player, args);
    }

    @Override
    public List<String> setSpawnSuggestions(Player player, String[] args) {
        return setSpawn.suggestions(player, args);
    }
}
