// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.jumppad;

import java.util.Locale;
import java.util.Objects;

public record JumpPadCombination(String id, boolean enabled, String plate, String block, JumpPadStyle style) {

    public JumpPadCombination {
        Objects.requireNonNull(id, "id");
        plate = normalize(plate);
        block = normalize(block);
        style = Objects.requireNonNullElse(style, JumpPadStyle.DEFAULT);
    }

    public JumpPadMath.Launch launch(float yaw) {
        return JumpPadMath.launch(yaw, style.power(), style.height());
    }

    private static String normalize(String material) {
        String value = Objects.requireNonNullElse(material, "").strip().toUpperCase(Locale.ROOT);
        return value.startsWith("MINECRAFT:") ? value.substring("MINECRAFT:".length()) : value;
    }
}
