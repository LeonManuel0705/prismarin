// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.cosmetics;

import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.prismarin.api.cosmetics.Cosmetic;
import net.prismarin.api.cosmetics.CosmeticTag;

public final class TagDisplay {

    private final Predicate<UUID> nicked;
    private final BiFunction<CosmeticTag, Locale, Component> texts;
    private final Map<UUID, Cosmetic> worn = new ConcurrentHashMap<>();
    private final Map<String, Component> rendered = new ConcurrentHashMap<>();
    private volatile CosmeticSettings.Tags settings = CosmeticSettings.Tags.DEFAULT;

    public TagDisplay(Predicate<UUID> nicked, BiFunction<CosmeticTag, Locale, Component> texts) {
        this.nicked = Objects.requireNonNull(nicked, "nicked");
        this.texts = Objects.requireNonNull(texts, "texts");
    }

    public static boolean visible(UUID viewer, UUID wearer, boolean nicked, BooleanSupplier seesThroughNicks) {
        return !nicked || viewer != null && (viewer.equals(wearer) || seesThroughNicks.getAsBoolean());
    }

    public CosmeticSettings.Tags settings() {
        return settings;
    }

    public void configure(CosmeticSettings.Tags value) {
        settings = Objects.requireNonNull(value, "settings");
        rendered.clear();
    }

    public boolean wear(UUID player, Cosmetic tag) {
        Cosmetic shown = tag != null && tag.tag().isPresent() ? tag : null;
        Cosmetic previous = shown == null ? worn.remove(player) : worn.put(player, shown);
        return !Objects.equals(previous, shown);
    }

    public void forget(UUID player) {
        worn.remove(player);
    }

    public void clear() {
        worn.clear();
        rendered.clear();
    }

    public Optional<Cosmetic> worn(UUID player) {
        return player == null ? Optional.empty() : Optional.ofNullable(worn.get(player));
    }

    public Optional<Component> shown(UUID wearer, UUID viewer, BooleanSupplier seesThroughNicks,
                                     Supplier<Locale> language) {
        Optional<Cosmetic> tag = worn(wearer);
        if (tag.isEmpty() || !visible(viewer, wearer, nicked.test(wearer), seesThroughNicks)) {
            return Optional.empty();
        }
        return Optional.of(render(tag.get(), language.get()));
    }

    public Component chat(TagPosition at, UUID wearer, UUID viewer, BooleanSupplier seesThroughNicks,
                          Supplier<Locale> language) {
        CosmeticSettings.Tags current = settings;
        return part(current.chat() && current.position() == at, wearer, viewer, seesThroughNicks, language);
    }

    public Component tablist(TagPosition at, UUID wearer, UUID viewer, BooleanSupplier seesThroughNicks,
                             Supplier<Locale> language) {
        CosmeticSettings.Tags current = settings;
        return part(current.tablist() && current.position() == at, wearer, viewer, seesThroughNicks, language);
    }

    public Component render(Cosmetic cosmetic, Locale language) {
        Optional<CosmeticTag> tag = cosmetic.tag();
        if (tag.isEmpty()) {
            return Component.empty();
        }
        Locale target = language == null ? Locale.ROOT : language;
        String key = target.toLanguageTag() + '\n' + tag.get().text().template(target);
        return rendered.computeIfAbsent(key, ignored -> texts.apply(tag.get(), target));
    }

    private Component part(boolean placed, UUID wearer, UUID viewer, BooleanSupplier seesThroughNicks,
                           Supplier<Locale> language) {
        return placed ? shown(wearer, viewer, seesThroughNicks, language).orElse(Component.empty())
                : Component.empty();
    }
}
