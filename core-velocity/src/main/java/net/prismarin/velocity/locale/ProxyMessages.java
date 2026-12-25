// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.locale;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.Player;
import java.util.Locale;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.locale.LocaleService;

public final class ProxyMessages {

    private final LocaleService locale;
    private final Locale fallback;
    private final PlayerLocaleRegistry players;

    public ProxyMessages(LocaleService locale, Locale fallback, PlayerLocaleRegistry players) {
        this.locale = locale;
        this.fallback = fallback;
        this.players = players;
    }

    public PlayerLocaleRegistry players() {
        return players;
    }

    public Locale fallback() {
        return fallback;
    }

    public Component render(CommandSource source, String key, TagResolver... resolvers) {
        return locale.render(key, localeOf(source), resolvers);
    }

    public void send(CommandSource source, String key, TagResolver... resolvers) {
        source.sendMessage(render(source, key, resolvers));
    }

    public LocaleService locale() {
        return locale;
    }

    public Locale localeOf(CommandSource source) {
        if (source instanceof Player player) {
            Optional<Locale> chosen = players.locale(player.getUniqueId());
            if (chosen.isPresent()) {
                return chosen.get();
            }
            Locale effective = player.getEffectiveLocale();
            if (effective != null) {
                return effective;
            }
        }
        return fallback;
    }
}
