// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.jumppad;

public final class JumpPadMath {

    public static final double MAX_SPEED = 3.9;

    public record Launch(double x, double y, double z) {
    }

    private JumpPadMath() {
        throw new AssertionError();
    }

    public static Launch launch(float yaw, double power, double height) {
        double radians = Math.toRadians(yaw);
        double forward = limit(power);
        return new Launch(clamp(-Math.sin(radians) * forward), limit(height), clamp(Math.cos(radians) * forward));
    }

    public static double limit(double value) {
        return Double.isFinite(value) ? Math.clamp(value, 0.0, MAX_SPEED) : 0.0;
    }

    private static double clamp(double value) {
        return Math.clamp(value, -MAX_SPEED, MAX_SPEED);
    }
}
