// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.status;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.prismarin.api.server.NetworkConnector;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.api.server.ServerStatus;
import net.prismarin.api.server.ServerStatusService;

public final class SelectingConnector implements NetworkConnector {

    @FunctionalInterface
    public interface Transport {
        CompletableFuture<Boolean> connect(UUID player, String server);
    }

    private final ServerDirectory directory;
    private final ServerStatusService statuses;
    private final Transport transport;
    private final Predicate<NetworkServer> closed;
    private final BiPredicate<UUID, NetworkServer> mayJoin;

    public SelectingConnector(ServerDirectory directory, ServerStatusService statuses, Transport transport) {
        this(directory, statuses, transport, server -> false);
    }

    public SelectingConnector(ServerDirectory directory, ServerStatusService statuses, Transport transport,
                              Predicate<NetworkServer> closed) {
        this(directory, statuses, transport, closed, (player, server) -> true);
    }

    public SelectingConnector(ServerDirectory directory, ServerStatusService statuses, Transport transport,
                              Predicate<NetworkServer> closed, BiPredicate<UUID, NetworkServer> mayJoin) {
        this.directory = directory;
        this.statuses = statuses;
        this.transport = transport;
        this.closed = closed;
        this.mayJoin = mayJoin;
    }

    @Override
    public CompletableFuture<Boolean> connect(UUID player, String server) {
        if (directory.byName(server).isEmpty()) {
            return CompletableFuture.completedFuture(false);
        }
        return transport.connect(player, server);
    }

    @Override
    public Optional<NetworkServer> pick(String group) {
        return ServerSelector.pick(open(group), statuses::status);
    }

    private List<NetworkServer> open(String group) {
        return directory.byGroup(group).stream().filter(server -> !closed.test(server)).toList();
    }

    private Optional<NetworkServer> choose(UUID player, String group) {
        List<NetworkServer> all = directory.byGroup(group);
        if (all.isEmpty() || !open(group).isEmpty()) {
            return pick(group);
        }
        List<NetworkServer> allowed = all.stream().filter(server -> mayJoin.test(player, server)).toList();
        List<NetworkServer> choice = allowed.isEmpty() ? all : allowed;
        return ServerSelector.pick(choice, statuses::status).or(() -> choice.stream().filter(server ->
                statuses.status(server.name()).filter(ServerStatus::online).isPresent()).findFirst())
                .or(() -> Optional.of(choice.getFirst()));
    }

    @Override
    public CompletableFuture<Optional<NetworkServer>> connectToGroup(UUID player, String group) {
        Optional<NetworkServer> target = choose(player, group);
        if (target.isEmpty()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return transport.connect(player, target.get().name())
                .thenApply(connected -> connected ? target : Optional.<NetworkServer>empty());
    }
}
