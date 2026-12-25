// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.admin;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

public record MaintenanceTarget(Kind kind, String name) {

    public enum Kind {
        NETWORK,
        SERVER,
        GROUP
    }

    public static final String NETWORK_ID = "network";
    public static final MaintenanceTarget NETWORK = new MaintenanceTarget(Kind.NETWORK, "");

    public MaintenanceTarget {
        Objects.requireNonNull(kind, "kind");
        name = kind == Kind.NETWORK ? "" : MaintenanceState.name(name);
    }

    public static MaintenanceTarget server(String name) {
        return new MaintenanceTarget(Kind.SERVER, name);
    }

    public static MaintenanceTarget group(String name) {
        return new MaintenanceTarget(Kind.GROUP, name);
    }

    public static Optional<MaintenanceTarget> parse(String id) {
        String value = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
        if (value.equals(NETWORK_ID)) {
            return Optional.of(NETWORK);
        }
        if (value.startsWith(MaintenanceState.SERVER_PREFIX)) {
            String name = value.substring(MaintenanceState.SERVER_PREFIX.length());
            return MaintenanceState.validName(name) ? Optional.of(server(name)) : Optional.empty();
        }
        if (value.startsWith(MaintenanceState.GROUP_PREFIX)) {
            String name = value.substring(MaintenanceState.GROUP_PREFIX.length());
            return MaintenanceState.validName(name) ? Optional.of(group(name)) : Optional.empty();
        }
        return Optional.empty();
    }

    public boolean isNetwork() {
        return kind == Kind.NETWORK;
    }

    public boolean isServer() {
        return kind == Kind.SERVER;
    }

    public boolean includes(String server, String group) {
        return switch (kind) {
            case NETWORK -> true;
            case SERVER -> name.equalsIgnoreCase(server);
            case GROUP -> name.equalsIgnoreCase(group);
        };
    }

    public String id() {
        return switch (kind) {
            case NETWORK -> NETWORK_ID;
            case SERVER -> MaintenanceState.SERVER_PREFIX + name;
            case GROUP -> MaintenanceState.GROUP_PREFIX + name;
        };
    }
}
