// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import com.velocitypowered.api.proxy.Player;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.shared.maintenance.MaintenanceNodes;
import net.prismarin.velocity.server.LobbyBalancer;

public final class MaintenanceAccess {

    private final Supplier<MaintenanceBook> book;
    private final ServerDirectory directory;
    private final BiPredicate<MaintenanceEntry, String> locked;

    MaintenanceAccess(Supplier<MaintenanceBook> book, ServerDirectory directory) {
        this(book, directory, (entry, server) -> false);
    }

    MaintenanceAccess(Supplier<MaintenanceBook> book, ServerDirectory directory,
                      BiPredicate<MaintenanceEntry, String> locked) {
        this.book = book;
        this.directory = directory;
        this.locked = locked;
    }

    void steer(LobbyBalancer lobbies) {
        lobbies.avoid(this::closed, (player, server) -> !mayJoin(player, server));
    }

    public boolean closed(String server) {
        return closing(server).isPresent();
    }

    boolean maintained(String server) {
        return closing(server).filter(entry -> !entry.blockOnly()).isPresent();
    }

    Optional<MaintenanceEntry> closing(String server) {
        return shut(server, group(server)).max(MaintenanceEntry.BY_WEIGHT);
    }

    public boolean mayJoin(Player player, String server) {
        return closedFor(player, server).isEmpty();
    }

    public Optional<MaintenanceEntry> closedFor(Player player, String server) {
        String group = group(server);
        return shut(server, group).filter(entry -> !allowed(player, entry, server, group))
                .max(MaintenanceEntry.BY_WEIGHT);
    }

    private Stream<MaintenanceEntry> shut(String server, String group) {
        MaintenanceBook current = book.get();
        return Stream.concat(current.closing().stream(), current.entries().values().stream()
                        .filter(entry -> entry.planned() && locked.test(entry, server)))
                .filter(entry -> !entry.target().isNetwork() && entry.target().includes(server, group));
    }

    public Optional<MaintenanceEntry> networkClosedFor(Player player) {
        return book.get().closing().stream()
                .filter(entry -> entry.target().isNetwork() && !allowed(player, entry, null))
                .max(MaintenanceEntry.BY_WEIGHT);
    }

    boolean covers(MaintenanceTarget target, String server) {
        return target.isNetwork() || server != null && target.includes(server, group(server));
    }

    boolean allowed(Player player, MaintenanceEntry entry) {
        MaintenanceTarget target = entry.target();
        return switch (target.kind()) {
            case NETWORK -> allowed(player, entry, null, null);
            case SERVER -> allowed(player, entry, target.name());
            case GROUP -> allowed(player, entry, null, target.name());
        };
    }

    boolean allowed(Player player, MaintenanceEntry entry, String server) {
        return allowed(player, entry, server, group(server));
    }

    private boolean allowed(Player player, MaintenanceEntry entry, String server, String group) {
        return MaintenanceNodes.open(player::hasPermission, entry.target(), entry.kind(), server, group)
                || book.get().access().stream().anyMatch(grant ->
                grant.belongsTo(player.getUniqueId(), player.getUsername()) && grant.opens(entry, server, group));
    }

    private String group(String server) {
        return server == null ? null : directory.byName(server).map(NetworkServer::group).orElse(null);
    }
}
