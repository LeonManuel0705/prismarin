// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.status;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.prismarin.api.queue.QueueResult;
import net.prismarin.api.queue.QueueService;
import net.prismarin.api.queue.QueueStatus;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.server.NetworkConnector;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.shared.network.ProxyLink;
import net.prismarin.shared.network.QueueCalls;

public final class QueueingConnector implements NetworkConnector {

    @FunctionalInterface
    public interface Door {

        Door OPEN = (player, target) -> Optional.empty();

        Optional<QueueResult> turnedAway(UUID player, QueueTarget target);
    }

    private final NetworkConnector direct;
    private final ServerDirectory directory;
    private final Supplier<Optional<QueueService>> queue;
    private final Door door;

    public QueueingConnector(NetworkConnector direct, ServerDirectory directory,
                             Supplier<Optional<QueueService>> queue) {
        this(direct, directory, queue, Door.OPEN);
    }

    public QueueingConnector(NetworkConnector direct, ServerDirectory directory,
                             Supplier<Optional<QueueService>> queue, Door door) {
        this.direct = direct;
        this.directory = directory;
        this.queue = queue;
        this.door = door;
    }

    @Override
    public CompletableFuture<Boolean> connect(UUID player, String server) {
        return direct.connect(player, server);
    }

    @Override
    public Optional<NetworkServer> pick(String group) {
        return direct.pick(group);
    }

    @Override
    public CompletableFuture<Optional<NetworkServer>> connectToGroup(UUID player, String group) {
        return travel(player, QueueTarget.group(group)).thenApply(result -> result.sent()
                        ? result.server().flatMap(directory::byName)
                        : Optional.<NetworkServer>empty())
                .exceptionallyCompose(error -> ProxyLink.carrierLeft(error)
                        ? CompletableFuture.completedFuture(Optional.<NetworkServer>empty())
                        : CompletableFuture.failedFuture(error));
    }

    public CompletableFuture<QueueResult> travel(UUID player, QueueTarget target) {
        Optional<QueueService> service = queue.get();
        if (service.isEmpty()) {
            return fallback(player, target);
        }
        CompletableFuture<QueueResult> joined = service.get() instanceof QueueCalls calls
                ? calls.travel(player, target)
                : service.get().join(player, target);
        return joined
                .exceptionallyCompose(error -> ProxyLink.carrierLeft(error) ? CompletableFuture.failedFuture(error)
                        : CompletableFuture.completedFuture(QueueResult.of(QueueStatus.DISABLED)))
                .thenCompose(result -> result.status() == QueueStatus.DISABLED
                        ? fallback(player, target)
                        : CompletableFuture.completedFuture(result));
    }

    public CompletableFuture<Boolean> leave(UUID player, QueueTarget target) {
        return queue.get().map(service -> service.leave(player, target))
                .orElseGet(() -> CompletableFuture.completedFuture(false));
    }

    private CompletableFuture<QueueResult> fallback(UUID player, QueueTarget target) {
        Optional<QueueResult> turnedAway = door.turnedAway(player, target);
        if (turnedAway.isPresent()) {
            return CompletableFuture.completedFuture(turnedAway.get());
        }
        if (target.isGroup()) {
            if (directory.byGroup(target.name()).isEmpty()) {
                return CompletableFuture.completedFuture(QueueResult.of(QueueStatus.UNKNOWN_TARGET));
            }
            return direct.connectToGroup(player, target.name()).thenApply(server -> server
                    .map(found -> QueueResult.sent(found.name()))
                    .orElseGet(() -> QueueResult.of(QueueStatus.NO_SERVER)));
        }
        Optional<NetworkServer> server = directory.byName(target.name());
        if (server.isEmpty()) {
            return CompletableFuture.completedFuture(QueueResult.of(QueueStatus.UNKNOWN_TARGET));
        }
        return direct.connect(player, server.get().name()).thenApply(connected -> connected
                ? QueueResult.sent(server.get().name())
                : QueueResult.of(QueueStatus.FAILED));
    }
}
