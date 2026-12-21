package net.prismarin.core.api;

import java.util.List;
import java.util.Optional;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

public interface LobbySpawnProvider {

    boolean handles(World world);

    default boolean handlesJoin(World world) {
        return handles(world);
    }

    default boolean handlesRespawn(World world) {
        return handles(world);
    }

    Optional<Location> spawn(Player player, World world);

    void setSpawn(Player player, String[] args);

    default List<String> setSpawnSuggestions(Player player, String[] args) {
        return List.of();
    }
}
