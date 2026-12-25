// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.cosmetics;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import net.prismarin.api.admin.NoticeText;
import net.prismarin.api.cosmetics.Cosmetic;
import net.prismarin.api.cosmetics.CosmeticService;
import net.prismarin.api.cosmetics.CosmeticSlot;
import net.prismarin.api.cosmetics.PlayerCosmetics;

public final class CosmeticPlaceholders {

    public static final String COUNT_PREFIX = "cosmetics_";
    public static final String SLOT_PREFIX = "cosmetic_";
    public static final String TAG = "tag";
    private static final String ID_SUFFIX = "_id";
    private static final String RARITY_SUFFIX = "_rarity";

    private final CosmeticService service;
    private final BiFunction<UUID, NoticeText, String> text;
    private final Function<Component, String> component;

    public CosmeticPlaceholders(CosmeticService service, BiFunction<UUID, NoticeText, String> text,
                                Function<Component, String> component) {
        this.service = service;
        this.text = text;
        this.component = component;
    }

    public static boolean candidate(String key) {
        return TAG.equals(key) || key.startsWith(COUNT_PREFIX) || key.startsWith(SLOT_PREFIX);
    }

    public static boolean relational(String key) {
        return TAG.equals(key);
    }

    public static String unavailable(String key) {
        return TAG.equals(key) ? "" : null;
    }

    public String resolve(UUID player, String key) {
        if (TAG.equals(key)) {
            return tag(player, null);
        }
        if (key.startsWith(COUNT_PREFIX)) {
            return count(player, key.substring(COUNT_PREFIX.length()));
        }
        if (!key.startsWith(SLOT_PREFIX)) {
            return null;
        }
        String rest = key.substring(SLOT_PREFIX.length());
        String part = "";
        for (String suffix : List.of(ID_SUFFIX, RARITY_SUFFIX)) {
            if (rest.endsWith(suffix)) {
                part = suffix;
                rest = rest.substring(0, rest.length() - suffix.length());
                break;
            }
        }
        Optional<CosmeticSlot> slot = CosmeticSlot.parse(rest);
        if (slot.isEmpty()) {
            return null;
        }
        Optional<Cosmetic> worn = player == null ? Optional.empty() : service.equipped(player, slot.get())
                .filter(cosmetic -> !slot.get().tag() || service.tag(player).isPresent());
        if (worn.isEmpty()) {
            return "";
        }
        Cosmetic cosmetic = worn.get();
        return switch (part) {
            case ID_SUFFIX -> cosmetic.id();
            case RARITY_SUFFIX -> service.rarity(cosmetic.rarity())
                    .map(rarity -> text.apply(player, rarity.name())).orElse(cosmetic.rarity());
            default -> text.apply(player, cosmetic.name());
        };
    }

    public String resolveRelational(UUID viewer, UUID target, String key) {
        return relational(key) ? tag(target, viewer) : null;
    }

    private String tag(UUID player, UUID viewer) {
        return player == null ? "" : service.tag(player, viewer).map(component).orElse("");
    }

    private String count(UUID player, String part) {
        List<CosmeticSlot> slots = service.slots();
        List<Cosmetic> listed = service.cosmetics().stream().filter(cosmetic -> slots.contains(cosmetic.slot()))
                .toList();
        long owned = player == null ? 0L : listed.stream().filter(cosmetic -> service.owns(player, cosmetic.id()))
                .count();
        long total = listed.stream().filter(cosmetic -> !cosmetic.hidden()
                || player != null && service.owns(player, cosmetic.id())).count();
        return switch (part) {
            case "owned" -> Long.toString(owned);
            case "total" -> Long.toString(total);
            case "percent" -> Long.toString(total == 0L ? 0L : Math.min(100L, owned * 100L / total));
            case "hidden" -> Boolean.toString(player != null && service.cached(player)
                    .map(PlayerCosmetics::hidesOthers).orElse(false));
            default -> null;
        };
    }
}
