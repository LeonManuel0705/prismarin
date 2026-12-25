// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.jumppad;

import java.util.Objects;

public record JumpPadStyle(double power, double height, String sound, String particle) {

    public static final JumpPadStyle DEFAULT = new JumpPadStyle(1.6, 1.0, "entity.firework_rocket.launch 1.0 1.2",
            "cloud 20");

    public JumpPadStyle {
        power = JumpPadMath.limit(power);
        height = JumpPadMath.limit(height);
        sound = Objects.requireNonNullElse(sound, "").strip();
        particle = Objects.requireNonNullElse(particle, "").strip();
    }

    public JumpPadStyle withLaunch(double newPower, double newHeight) {
        return new JumpPadStyle(newPower, newHeight, sound, particle);
    }
}
