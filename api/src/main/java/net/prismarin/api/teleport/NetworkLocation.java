// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.teleport;

import java.util.Objects;

public record NetworkLocation(String server, String world, double x, double y, double z, float yaw, float pitch) {

    public NetworkLocation {
        server = Objects.requireNonNull(server, "server").strip();
        world = Objects.requireNonNull(world, "world").strip();
        if (server.isEmpty() || world.isEmpty()) {
            throw new IllegalArgumentException("a network location needs a server and a world");
        }
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            throw new IllegalArgumentException("coordinates must be finite numbers");
        }
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) {
            throw new IllegalArgumentException("yaw and pitch must be finite numbers");
        }
    }

    public boolean onServer(String name) {
        return name != null && server.equalsIgnoreCase(name.strip());
    }

    public int blockX() {
        return (int) Math.floor(x);
    }

    public int blockY() {
        return (int) Math.floor(y);
    }

    public int blockZ() {
        return (int) Math.floor(z);
    }

    public NetworkLocation withPosition(double x, double y, double z) {
        return new NetworkLocation(server, world, x, y, z, yaw, pitch);
    }
}
