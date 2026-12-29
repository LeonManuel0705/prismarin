// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.queue.QueueResult;
import net.prismarin.api.queue.QueueStatus;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.velocity.server.TravelGate;

final class MaintenanceGate implements TravelGate {

    private final ProxyServer proxy;
    private final ServerDirectory directory;
    private final MaintenanceAccess access;
    private final MaintenanceTexts texts;

    MaintenanceGate(ProxyServer proxy, ServerDirectory directory, MaintenanceAccess access, MaintenanceTexts texts) {
        this.proxy = proxy;
        this.directory = directory;
        this.access = access;
        this.texts = texts;
    }

    @Override
    public boolean closed(String server) {
        return access.closed(server);
    }

    @Override
    public boolean closed(QueueTarget target) {
        return every(target, access::closed);
    }

    @Override
    public boolean maintained(String server) {
        return access.maintained(server);
    }

    @Override
    public boolean maintained(QueueTarget target) {
        return every(target, access::maintained);
    }

    private boolean every(QueueTarget target, Predicate<String> closed) {
        List<String> servers = servers(target);
        return !servers.isEmpty() && servers.stream().allMatch(closed);
    }

    @Override
    public boolean mayJoin(Player player, String server) {
        return access.mayJoin(player, server);
    }

    @Override
    public boolean mayJoin(UUID player, String server) {
        return proxy.getPlayer(player).map(online -> mayJoin(online, server)).orElse(true);
    }

    @Override
    public boolean lockedOut(Player player) {
        return access.networkClosedFor(player).isPresent();
    }

    @Override
    public boolean turnedAway(Player player, QueueTarget target) {
        Optional<MaintenanceEntry> entry = reason(target, server -> access.closedFor(player, server));
        entry.ifPresent(found -> player.sendMessage(texts.refusal(player, found, name(player, "server", target))));
        return entry.isPresent();
    }

    @Override
    public Optional<QueueResult> turnedAway(UUID player, QueueTarget target) {
        return proxy.getPlayer(player).filter(online -> turnedAway(online, target))
                .map(online -> QueueResult.of(QueueStatus.MAINTENANCE));
    }

    @Override
    public void leftQueue(Player player, QueueTarget target) {
        Optional<MaintenanceEntry> refusing = reason(target, server -> access.closedFor(player, server));
        String key = refusing.isPresent() ? "maintenance.queue-left" : "maintenance.queue-left-access";
        String soon = refusing.isPresent() ? "maintenance.queue-left-soon" : "maintenance.queue-left-access-soon";
        TagResolver name = name(player, "target", target);
        refusing.or(() -> reason(target, access::closing)).ifPresentOrElse(
                entry -> player.sendMessage(entry.planned()
                        ? texts.detailed(player, soon, entry, false, name,
                                texts.until(player, "left", entry.startAt()))
                        : texts.detailed(player, key, entry, false, name)),
                () -> texts.send(player, key, name, Placeholder.component("details", Component.empty())));
    }

    private Optional<MaintenanceEntry> reason(QueueTarget target,
                                              Function<String, Optional<MaintenanceEntry>> closing) {
        List<MaintenanceEntry> entries = new ArrayList<>();
        for (String server : servers(target)) {
            Optional<MaintenanceEntry> entry = closing.apply(server);
            if (entry.isEmpty()) {
                return Optional.empty();
            }
            entries.add(entry.get());
        }
        return entries.stream().min(MaintenanceEntry.BY_END.thenComparing(MaintenanceEntry::blockOnly));
    }

    private TagResolver name(Player viewer, String placeholder, QueueTarget target) {
        return target.isGroup() ? texts.group(viewer, placeholder, target.name())
                : Placeholder.unparsed(placeholder, directory.byName(target.name()).map(NetworkServer::name)
                        .orElse(target.name()));
    }

    private List<String> servers(QueueTarget target) {
        return target.isServer() ? List.of(target.name())
                : directory.byGroup(target.name()).stream().map(NetworkServer::name).toList();
    }
}
