// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.rank;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.prismarin.core.config.RankDisplaySettings;
import net.prismarin.shared.text.PrefixStyle;
import net.prismarin.shared.text.TextFormatter;
import org.bukkit.entity.Player;

public final class RankDisplayProvider implements RankFormatProvider {

    private static final int CACHE_LIMIT = 1024;

    private final RankFormatProvider delegate;
    private final Supplier<RankDisplaySettings> settings;
    private final TextFormatter formatter;
    private final Map<List<Object>, Component> cache = new ConcurrentHashMap<>();

    public RankDisplayProvider(RankFormatProvider delegate, RankDisplaySettings settings, TextFormatter formatter) {
        this(delegate, () -> settings, formatter);
    }

    public RankDisplayProvider(RankFormatProvider delegate, Supplier<RankDisplaySettings> settings,
                               TextFormatter formatter) {
        this.delegate = delegate;
        this.settings = settings;
        this.formatter = formatter;
    }

    @Override
    public Component prefix(Player player) {
        return render(settings.get().beforeName(), delegate.prefix(player), delegate.label(player));
    }

    @Override
    public Component ownPrefix(Player player) {
        return render(settings.get().beforeName(), delegate.ownPrefix(player), delegate.ownLabel(player));
    }

    @Override
    public Component label(Player player) {
        return render(settings.get().alone(), delegate.prefix(player), delegate.label(player));
    }

    @Override
    public Component ownLabel(Player player) {
        return render(settings.get().alone(), delegate.ownPrefix(player), delegate.ownLabel(player));
    }

    @Override
    public int weight(Player player) {
        return delegate.weight(player);
    }

    @Override
    public NamedTextColor nameColor(Player player) {
        return delegate.nameColor(player);
    }

    @Override
    public Component suffix(Player player) {
        return delegate.suffix(player);
    }

    @Override
    public TextColor chatColor(Player player) {
        return delegate.chatColor(player);
    }

    Component render(String template, Component prefix, Component label) {
        Component safePrefix = prefix == null ? Component.empty() : prefix;
        Component safeLabel = label == null ? safePrefix : label;
        String trim = settings.get().trim();
        List<Object> key = List.of(template, trim, safePrefix, safeLabel);
        Component cached = cache.get(key);
        if (cached != null) {
            return cached;
        }
        if (cache.size() > CACHE_LIMIT) {
            cache.clear();
        }
        return cache.computeIfAbsent(key, ignored -> {
            Component rank = PrefixStyle.trimTrailing(safeLabel, trim);
            if (!PrefixStyle.visible(rank) && !PrefixStyle.visible(safePrefix)) {
                return Component.empty();
            }
            if (template.equals(RankDisplaySettings.PREFIX)) {
                return safePrefix;
            }
            if (template.equals(RankDisplaySettings.RANK)) {
                return rank;
            }
            return formatter.format(template, Placeholder.component("prefix", safePrefix),
                    Placeholder.component("rank", rank));
        });
    }
}
