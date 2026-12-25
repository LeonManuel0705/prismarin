// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.warp;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.economy.EconomyService;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.warp.Warp;
import net.prismarin.api.warp.WarpRules;
import net.prismarin.core.command.CurrencyNames;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.core.travel.TravelSettings;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.text.Numbers;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

@Singleton
public final class WarpTexts {

    private static final Pattern LINE_BREAK = Pattern.compile("(?i)<newline>|<br>|\\n");

    private final LocaleService locale;
    private final ProfileService profiles;
    private final EconomyService economy;
    private final PaperWarps warps;
    private final CoreConfig config;

    @Inject
    public WarpTexts(LocaleService locale, ProfileService profiles, EconomyService economy, PaperWarps warps,
                     CoreConfig config) {
        this.locale = locale;
        this.profiles = profiles;
        this.economy = economy;
        this.warps = warps;
        this.config = config;
    }

    public LocaleService locale() {
        return locale;
    }

    public Component render(String key, Locale target, TagResolver... values) {
        return locale.render(key, target, values);
    }

    public void send(CommandSender sender, String key, TagResolver... values) {
        sender.sendMessage(locale.render(key, language(sender), values));
    }

    public Locale language(CommandSender sender) {
        return sender instanceof Player player ? PlayerLocales.of(player, profiles)
                : Locale.forLanguageTag(config.defaultLocale());
    }

    public Component name(Warp warp) {
        return locale.format(warp.shownName());
    }

    public String plainName(Warp warp) {
        return PlainTextComponentSerializer.plainText().serialize(name(warp));
    }

    public List<Component> description(Warp warp, Locale target) {
        List<Component> lines = new ArrayList<>();
        if (warp.description().isEmpty()) {
            return lines;
        }
        for (String line : LINE_BREAK.split(warp.description())) {
            lines.add(locale.render("warps.menu.warp.description", target,
                    Placeholder.component("text", locale.format(line))));
        }
        return lines;
    }

    public Component category(String id, Locale target) {
        if (id.isEmpty()) {
            return locale.render("warps.word.none", target);
        }
        return warps.settings().category(id).map(category -> locale.format(category.name(target)))
                .orElseGet(() -> Component.text(id));
    }

    public Component permission(Warp warp, Locale target) {
        return warp.restricted() ? Component.text(warp.permission()) : locale.render("warps.word.none", target);
    }

    public Component mode(WarpRules.Mode mode, Locale target) {
        return locale.render("warps.word." + mode.id(), target);
    }

    public Component places(WarpRules rules, Locale target) {
        return rules.places().isEmpty() ? locale.render("warps.word.none", target)
                : Component.text(String.join(", ", rules.places()));
    }

    public Component cost(TravelSettings settings, Locale target) {
        if (!settings.paid()) {
            return locale.render("warps.word.free", target);
        }
        Component currency = economy.currency(settings.currency())
                .map(found -> CurrencyNames.render(locale, found, target))
                .orElseGet(() -> Component.text(settings.currency()));
        String key = warps.travel().charge(settings).isPresent() ? "warps.word.price" : "warps.word.price-unused";
        return locale.render(key, target,
                Placeholder.unparsed("amount", Numbers.format(settings.cost(), target)),
                Placeholder.component("currency", currency));
    }

    public TagResolver[] edited(Warp after, String place, Locale target) {
        WarpSettings settings = warps.settings();
        WarpRules rules = settings.ownRules(after);
        return new TagResolver[] {
                Placeholder.unparsed("warp", after.name()),
                Placeholder.component("name", name(after)),
                Placeholder.unparsed("icon", after.icon().isEmpty() ? settings.defaultIcon() : after.icon()),
                Placeholder.component("category", category(after.category(), target)),
                Placeholder.component("permission", permission(after, target)),
                Placeholder.component("cost", cost(settings.teleport(after), target)),
                Placeholder.component("mode", mode(rules.mode(), target)),
                Placeholder.unparsed("place", place)
        };
    }
}
