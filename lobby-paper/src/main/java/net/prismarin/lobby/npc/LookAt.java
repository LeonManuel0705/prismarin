// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

public final class LookAt {

    public static final float MIN_TURN_DEGREES = 1.0f;

    public record Angles(float yaw, float pitch) {

        public Angles {
            yaw = wrap(yaw);
            pitch = Math.clamp(pitch, -90.0f, 90.0f);
        }
    }

    private LookAt() {
        throw new AssertionError();
    }

    public static Angles towards(double dx, double dy, double dz) {
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) Math.toDegrees(-Math.atan2(dy, horizontal));
        return new Angles(yaw, pitch);
    }

    public static boolean turned(Angles from, Angles to) {
        if (from == null) {
            return true;
        }
        return Math.abs(wrap(to.yaw() - from.yaw())) >= MIN_TURN_DEGREES
                || Math.abs(to.pitch() - from.pitch()) >= MIN_TURN_DEGREES;
    }

    public static boolean within(double dx, double dy, double dz, double radius) {
        return dx * dx + dy * dy + dz * dz <= radius * radius;
    }

    static float wrap(float degrees) {
        float wrapped = degrees % 360.0f;
        if (wrapped >= 180.0f) {
            wrapped -= 360.0f;
        } else if (wrapped < -180.0f) {
            wrapped += 360.0f;
        }
        return wrapped;
    }
}
