// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import java.util.Objects;
import java.util.Optional;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.teleport.TeleportKind;

public record TravelRequest(TeleportKind kind, String name, Destination destination, TravelSettings settings,
                            PlaceRules rules, String bypassRulesPermission, boolean unsafe, String retryCommand,
                            ArrivalText arrival) {

    public sealed interface Destination permits Exact, ServerSpawn {
    }

    public record Exact(NetworkLocation location) implements Destination {

        public Exact {
            Objects.requireNonNull(location, "location");
        }
    }

    public record ServerSpawn(QueueTarget target) implements Destination {

        public ServerSpawn {
            Objects.requireNonNull(target, "target");
        }
    }

    public TravelRequest {
        Objects.requireNonNull(kind, "kind");
        name = name == null ? "" : name;
        Objects.requireNonNull(destination, "destination");
        Objects.requireNonNull(settings, "settings");
        rules = rules == null ? PlaceRules.EVERYWHERE : rules;
        bypassRulesPermission = bypassRulesPermission == null ? "" : bypassRulesPermission;
        arrival = arrival == null ? ArrivalText.PLAIN : arrival;
    }

    public Optional<NetworkLocation> location() {
        return destination instanceof Exact exact ? Optional.of(exact.location()) : Optional.empty();
    }

    public Optional<String> retry() {
        return retryCommand == null || retryCommand.isBlank() ? Optional.empty() : Optional.of(retryCommand);
    }

    public boolean local(String server, String group) {
        return switch (destination) {
            case Exact exact -> exact.location().onServer(server);
            case ServerSpawn spawn -> spawn.target().isServer()
                    ? spawn.target().name().equalsIgnoreCase(server)
                    : spawn.target().name().equalsIgnoreCase(group);
        };
    }

    public QueueTarget target() {
        return switch (destination) {
            case Exact exact -> QueueTarget.server(exact.location().server());
            case ServerSpawn spawn -> spawn.target();
        };
    }
}
