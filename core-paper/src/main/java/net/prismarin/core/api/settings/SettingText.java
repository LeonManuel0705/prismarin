// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.api.settings;

import java.util.Locale;
import java.util.Objects;
import java.util.function.BiFunction;
import net.kyori.adventure.text.Component;
import net.prismarin.api.locale.LocaleService;
import org.bukkit.entity.Player;

@FunctionalInterface
public interface SettingText {

    Component render(Player viewer, Locale locale, LocaleService texts);

    static SettingText key(String key) {
        Objects.requireNonNull(key, "key");
        return (viewer, locale, texts) -> texts.render(key, locale);
    }

    static SettingText optionalKey(String key) {
        Objects.requireNonNull(key, "key");
        return (viewer, locale, texts) -> key.equals(texts.raw(key, locale)) ? Component.empty()
                : texts.render(key, locale);
    }

    static SettingText of(Component text) {
        Objects.requireNonNull(text, "text");
        return (viewer, locale, texts) -> text;
    }

    static SettingText of(BiFunction<Player, Locale, Component> text) {
        Objects.requireNonNull(text, "text");
        return (viewer, locale, texts) -> text.apply(viewer, locale);
    }
}
