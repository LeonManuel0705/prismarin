package net.prismarin.core.travel;

import java.util.Optional;

public final class SafeSpots {

    public static final int RADIUS = 3;
    public static final double MAX_DROP = 3d;
    public static final double ANY_DROP = Double.POSITIVE_INFINITY;

    private static final double BODY_HEIGHT = 1.8d;
    private static final double HALF_WIDTH = 0.3d;
    private static final double EPSILON = 1.0E-4d;

    public interface BlockProbe {

        int minHeight();

        int maxHeight();

        double top(int x, int y, int z);

        boolean dangerous(int x, int y, int z);

        default boolean blocks(int x, int y, int z, Body body) {
            double top = top(x, y, z);
            return top > 0d && y + top > body.minY() && y < body.maxY();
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
        int bx = floor(x);
        int bz = floor(z);
        int feet = floor(y);
        int head = floor(y + BODY_HEIGHT - EPSILON);
        for (int by = feet; by <= head; by++) {
            if (!inside(probe, by)) {
                continue;
            }
            if (probe.dangerous(bx, by, bz)) {
                return false;
            }
            double top = probe.top(bx, by, bz);
            if (top > 0d && by + top > y + EPSILON) {
                return false;
            }
        }
        if (!besideClear(probe, Body.at(x, y, z), bx, bz, feet, head)) {
            return false;
        }
        if (inside(probe, feet)) {
            double top = probe.top(bx, feet, bz);
            if (top > 0d && Math.abs(feet + top - y) <= EPSILON) {
                return true;
            }
        }
        for (int by = Math.min(feet - 1, probe.maxHeight() - 1); by >= probe.minHeight(); by--) {
            if (probe.dangerous(bx, by, bz)) {
                return false;
            }
            double top = probe.top(bx, by, bz);
            if (top > 0d) {
                return y - (by + top) <= maxDrop + EPSILON;
            }
            if (y - (by + 2) > maxDrop) {
                return false;
            }
        }
        return false;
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

    private static boolean besideClear(BlockProbe probe, Body body, int bx, int bz, int feet, int head) {
        for (int cx = floor(body.minX()); cx <= floor(body.maxX()); cx++) {
            for (int cz = floor(body.minZ()); cz <= floor(body.maxZ()); cz++) {
                if (cx == bx && cz == bz) {
                    continue;
                }
                for (int by = feet - 1; by <= head; by++) {
                    if (!inside(probe, by)) {
                        continue;
                    }
                    if (by >= feet && probe.dangerous(cx, by, cz) || probe.blocks(cx, by, cz, body)) {
                        return false;
                    }
                }
            }
        }
        return true;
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
