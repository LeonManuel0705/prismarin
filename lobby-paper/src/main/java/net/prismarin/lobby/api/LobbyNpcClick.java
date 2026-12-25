// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.api;

import java.util.Locale;
import java.util.Optional;

public enum LobbyNpcClick {
    RIGHT_CLICK("right-click"),
    LEFT_CLICK("left-click"),
    SHIFT_RIGHT_CLICK("shift-right-click"),
    SHIFT_LEFT_CLICK("shift-left-click");

    private final String id;

    LobbyNpcClick(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public boolean left() {
        return this == LEFT_CLICK || this == SHIFT_LEFT_CLICK;
    }

    public boolean sneaking() {
        return this == SHIFT_RIGHT_CLICK || this == SHIFT_LEFT_CLICK;
    }

    public LobbyNpcClick base() {
        return left() ? LEFT_CLICK : RIGHT_CLICK;
    }

    public static LobbyNpcClick of(boolean left, boolean sneaking) {
        if (left) {
            return sneaking ? SHIFT_LEFT_CLICK : LEFT_CLICK;
        }
        return sneaking ? SHIFT_RIGHT_CLICK : RIGHT_CLICK;
    }

    public static Optional<LobbyNpcClick> byId(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String normalized = value.strip().toLowerCase(Locale.ROOT).replace('_', '-').replace(' ', '-');
        for (LobbyNpcClick click : values()) {
            if (click.id.equals(normalized) || click.id.replace("-click", "").equals(normalized)) {
                return Optional.of(click);
            }
        }
        return Optional.empty();
    }
}
