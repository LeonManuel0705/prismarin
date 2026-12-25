// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.jumppad;

import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

public record JumpPad(String id, String world, int x, int y, int z, float yaw, JumpPadStyle style) {

    public static final Pattern ID = Pattern.compile("[a-z0-9][a-z0-9-]{0,31}");

    public JumpPad {
        if (!validId(id)) {
            throw new IllegalArgumentException("'" + id + "' is no jump pad id, use " + ID.pattern());
        }
        id = id.toLowerCase(Locale.ROOT);
        Objects.requireNonNull(world, "world");
        yaw = Float.isFinite(yaw) ? Math.round(yaw * 10.0f) / 10.0f : 0.0f;
        style = Objects.requireNonNullElse(style, JumpPadStyle.DEFAULT);
    }

    public static boolean validId(String id) {
        return id != null && ID.matcher(id.toLowerCase(Locale.ROOT)).matches();
    }

    public JumpPadMath.Launch launch() {
        return JumpPadMath.launch(yaw, style.power(), style.height());
    }
}
