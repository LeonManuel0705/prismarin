package net.prismarin.core.api.settings;

import java.util.Locale;
import java.util.Objects;
import java.util.function.BiFunction;
import net.kyori.adventure.text.Component;
import net.prismarin.api.locale.LocaleService;
import org.bukkit.entity.Player;

@FunctionalInterface
public interface SettingLabel {

    Component render(Player viewer, Locale locale, String option, LocaleService texts);

    static SettingLabel keys(String prefix) {
        Objects.requireNonNull(prefix, "prefix");
        return (viewer, locale, option, texts) -> {
            String key = prefix + option;
            return key.equals(texts.raw(key, locale)) ? Component.text(option) : texts.render(key, locale);
        };
    }

    static SettingLabel of(BiFunction<Locale, String, Component> label) {
        Objects.requireNonNull(label, "label");
        return (viewer, locale, option, texts) -> label.apply(locale, option);
    }
}
