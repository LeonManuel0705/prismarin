// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import java.util.Optional;

public final class SafeSpots {

    public static final int RADIUS = 3;
    public static final double MAX_DROP = 3d;
    public static final double ANY_DROP = Double.POSITIVE_INFINITY;

    private static final double BODY_HEIGHT = 1.8d;
    private static final double HALF_WIDTH = 0.3d;
    private static final double EPSILON = 1.0E-4d;
    // Minecraft looks 0.2 below the feet for the block a player steps on, so a carpet on magma still burns
    private static final double STEP_ON_DEPTH = 0.2d;

    public interface BlockProbe {

        int minHeight();

        int maxHeight();

        double top(int x, int y, int z);

        boolean dangerous(int x, int y, int z);

        default boolean blocks(int x, int y, int z, Body body) {
            double top = top(x, y, z);
            return top > 0d && y + top > body.minY() && y < body.maxY();
        }

        default double topUnder(int x, int y, int z, Body body) {
            return top(x, y, z);
        }
    }

    public record Body(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {

        static Body at(double x, double y, double z) {
            return new Body(x - HALF_WIDTH + EPSILON, y + EPSILON, z - HALF_WIDTH + EPSILON,
                    x + HALF_WIDTH - EPSILON, y + BODY_HEIGHT - EPSILON, z + HALF_WIDTH - EPSILON);
        }
    }

    public record Spot(double x, double y, double z) {
    }

    private SafeSpots() {
        throw new AssertionError();
    }

    public static Spot centred(double x, double y, double z) {
        return new Spot(floor(x) + 0.5d, y, floor(z) + 0.5d);
    }

    public static Optional<Spot> find(BlockProbe probe, double x, double y, double z) {
        return find(probe, x, y, z, MAX_DROP);
    }

    public static Optional<Spot> find(BlockProbe probe, double x, double y, double z, double maxDrop) {
        if (safe(probe, x, y, z, maxDrop)) {
            return Optional.of(new Spot(x, y, z));
        }
        return nearest(probe, x, y, z, maxDrop);
    }

    public static boolean safe(BlockProbe probe, double x, double y, double z) {
        return safe(probe, x, y, z, MAX_DROP);
    }

    public static boolean safe(BlockProbe probe, double x, double y, double z, double maxDrop) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || y < probe.minHeight()) {
            return false;
        }
        Body body = Body.at(x, y, z);
        int feet = floor(y);
        int head = floor(y + BODY_HEIGHT - EPSILON);
        double ground = Double.NEGATIVE_INFINITY;
        for (int cx = floor(body.minX()); cx <= floor(body.maxX()); cx++) {
            for (int cz = floor(body.minZ()); cz <= floor(body.maxZ()); cz++) {
                if (!roomy(probe, body, cx, cz, feet, head)) {
                    return false;
                }
                ground = Math.max(ground, ground(probe, body, cx, cz, y, maxDrop));
            }
        }
        if (ground == Double.NEGATIVE_INFINITY || y - ground > maxDrop + EPSILON) {
            return false;
        }
        return landsClear(probe, body, x, y, z, ground);
    }

    public static Optional<Spot> nearest(BlockProbe probe, double x, double y, double z, double maxDrop) {
        int bx = floor(x);
        int bz = floor(z);
        int below = floor(y) - 1;
        Spot best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int dy = 0; dy <= RADIUS * 2; dy++) {
            int offsetY = dy % 2 == 0 ? dy / 2 : -(dy + 1) / 2;
            int fy = below + offsetY;
            if (!inside(probe, fy)) {
                continue;
            }
            for (int dx = -RADIUS; dx <= RADIUS; dx++) {
                for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                    int cx = bx + dx;
                    int cz = bz + dz;
                    double top = probe.top(cx, fy, cz);
                    if (top <= 0d || probe.dangerous(cx, fy, cz)) {
                        continue;
                    }
                    Spot spot = new Spot(cx + 0.5d, fy + top, cz + 0.5d);
                    double distance = square(spot.x() - x) + square(spot.y() - y) + square(spot.z() - z);
                    if (distance < bestDistance - EPSILON && safe(probe, spot.x(), spot.y(), spot.z(), maxDrop)) {
                        best = spot;
                        bestDistance = distance;
                    }
                }
            }
        }
        return Optional.ofNullable(best);
    }

    private static boolean roomy(BlockProbe probe, Body body, int cx, int cz, int feet, int head) {
        for (int by = feet - 1; by <= head; by++) {
            if (!inside(probe, by)) {
                continue;
            }
            if (by >= feet && probe.dangerous(cx, by, cz) || probe.blocks(cx, by, cz, body)) {
                return false;
            }
        }
        return true;
    }

    private static double ground(BlockProbe probe, Body body, int cx, int cz, double y, double maxDrop) {
        for (int by = Math.min(floor(y), probe.maxHeight() - 1); by >= probe.minHeight(); by--) {
            double top = probe.topUnder(cx, by, cz, body);
            if (top > 0d && by + top <= y + EPSILON) {
                return by + top;
            }
            if (y - (by + 2) > maxDrop) {
                break;
            }
        }
        return Double.NEGATIVE_INFINITY;
    }

    private static boolean landsClear(BlockProbe probe, Body body, double x, double y, double z, double ground) {
        int lowest = Math.max(floor(ground - EPSILON) - 1, probe.minHeight());
        int stepOn = floor(ground - STEP_ON_DEPTH);
        double nearest = Double.MAX_VALUE;
        boolean hurts = false;
        for (int cx = floor(body.minX()); cx <= floor(body.maxX()); cx++) {
            for (int cz = floor(body.minZ()); cz <= floor(body.maxZ()); cz++) {
                for (int by = Math.min(floor(y), probe.maxHeight() - 1); by >= lowest; by--) {
                    boolean dangerous = probe.dangerous(cx, by, cz);
                    if (dangerous && by + 1 > ground + EPSILON) {
                        return false;
                    }
                    double top = probe.topUnder(cx, by, cz, body);
                    if (top <= 0d || Math.abs(by + top - ground) > EPSILON) {
                        continue;
                    }
                    boolean burns = dangerous
                            || stepOn != by && inside(probe, stepOn) && probe.dangerous(cx, stepOn, cz);
                    double distance = square(cx + 0.5d - x) + square(by + 0.5d - y) + square(cz + 0.5d - z);
                    if (distance < nearest - EPSILON) {
                        nearest = distance;
                        hurts = burns;
                    } else if (distance <= nearest + EPSILON) {
                        hurts |= burns;
                    }
                }
            }
        }
        return !hurts;
    }

    private static boolean inside(BlockProbe probe, int y) {
        return y >= probe.minHeight() && y < probe.maxHeight();
    }

    private static int floor(double value) {
        return (int) Math.floor(value);
    }

    private static double square(double value) {
        return value * value;
    }
}
