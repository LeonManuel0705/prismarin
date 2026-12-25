// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.api;

import java.util.Map;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

public interface ChatDecorator {

    default Component prefix(Player source, Audience viewer) {
        return Component.empty();
    }

    default Component afterRank(Player source, Audience viewer) {
        return Component.empty();
    }

    default Component suffix(Player source, Audience viewer) {
        return Component.empty();
    }

    default Component message(Player source, Audience viewer, Component message) {
        return message;
    }

    default Map<String, Component> placeholders(Player source, Audience viewer) {
        return Map.of();
    }
}
