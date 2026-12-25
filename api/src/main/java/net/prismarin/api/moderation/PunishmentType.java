// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.moderation;

public enum PunishmentType {
    BAN,
    MUTE,
    KICK,
    WARN;

    public boolean lasting() {
        return this == BAN || this == MUTE;
    }
}
