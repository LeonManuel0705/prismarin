// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.prismarin.api.teleport.NetworkLocation;

public record ImportWorlds(List<Loaded> loaded, boolean lobbyServer, Set<String> lobbies) {

    private static final double SAME_PLACE = 0.001;

    public record Loaded(UUID id, String name) {
    }

    public record Resolved(NetworkLocation at, boolean loaded) {
    }

    private record Found(String name, boolean loaded) {
    }

    public ImportWorlds {
        loaded = List.copyOf(loaded);
        lobbies = Set.copyOf(lobbies.stream().map(name -> name.toLowerCase(Locale.ROOT)).toList());
    }

    public ImportWorlds withLobbies(Collection<String> listed) {
        if (!lobbyServer) {
            return this;
        }
        Set<String> all = new HashSet<>(lobbies);
        listed.forEach(name -> all.add(name.toLowerCase(Locale.ROOT)));
        return new ImportWorlds(loaded, true, all);
    }

    public boolean lobby(String world) {
        return lobbies.contains(world.toLowerCase(Locale.ROOT));
    }

    public Optional<String> main() {
        return loaded.stream().map(Loaded::name).findFirst();
    }

    public boolean main(String world) {
        return main().filter(name -> name.equalsIgnoreCase(world)).isPresent();
    }

    public Optional<Resolved> resolve(String server, EssentialsFiles.Place place) {
        return find(place).map(world -> new Resolved(new NetworkLocation(server, world.name(), place.x(), place.y(),
                place.z(), place.yaw(), place.pitch()), world.loaded()));
    }

    private Optional<Found> find(EssentialsFiles.Place place) {
        Optional<UUID> id = EssentialsFiles.uuid(place.world());
        Optional<Found> here = id.flatMap(this::named)
                .or(() -> named(place.world()))
                .or(() -> named(place.worldName()))
                .map(name -> new Found(name, true));
        if (here.isPresent()) {
            return here;
        }
        String name = place.worldName().isEmpty() && id.isEmpty() ? place.world() : place.worldName();
        return name.isEmpty() ? Optional.empty() : Optional.of(new Found(name, false));
    }

    private Optional<String> named(UUID id) {
        return loaded.stream().filter(world -> world.id().equals(id)).map(Loaded::name).findFirst();
    }

    private Optional<String> named(String name) {
        return loaded.stream().map(Loaded::name).filter(name::equalsIgnoreCase).findFirst();
    }

    static boolean same(NetworkLocation first, NetworkLocation second) {
        return first.server().equalsIgnoreCase(second.server()) && first.world().equalsIgnoreCase(second.world())
                && Math.abs(first.x() - second.x()) < SAME_PLACE && Math.abs(first.y() - second.y()) < SAME_PLACE
                && Math.abs(first.z() - second.z()) < SAME_PLACE;
    }
}
