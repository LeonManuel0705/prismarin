package net.prismarin.lobby.parkour;

public record ParkourPoint(int x, int y, int z, float yaw) {

    public ParkourPoint {
        yaw = Float.isFinite(yaw) ? Math.round(wrap(yaw) * 10.0f) / 10.0f : 0.0f;
    }

    public boolean at(int blockX, int blockY, int blockZ) {
        return x == blockX && y == blockY && z == blockZ;
    }

    public boolean samePlate(ParkourPoint other) {
        return other != null && at(other.x, other.y, other.z);
    }

    private static float wrap(float value) {
        float wrapped = value % 360.0f;
        if (wrapped >= 180.0f) {
            wrapped -= 360.0f;
        }
        if (wrapped < -180.0f) {
            wrapped += 360.0f;
        }
        return wrapped;
    }
}
