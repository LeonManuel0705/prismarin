// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.cosmetics;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import net.prismarin.core.display.DisplayParts;

public enum TagPosition {
    BEFORE_RANK("before-rank"),
    AFTER_RANK("after-rank"),
    AFTER_NAME("after-name");

    public static final TagPosition DEFAULT = AFTER_NAME;

    private final String id;

    TagPosition(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static Optional<TagPosition> byId(String id) {
        if (id == null) {
            return Optional.empty();
        }
        String key = id.strip().toLowerCase(Locale.ROOT).replace('_', '-');
        return Arrays.stream(values()).filter(position -> position.id.equals(key)).findFirst();
    }

    public static String ids() {
        return Arrays.stream(values()).map(TagPosition::id).collect(Collectors.joining(", "));
    }

    public Component prefix(Component rank, Component tag) {
        return DisplayParts.prefix(this == BEFORE_RANK ? List.of(tag) : List.of(), rank,
                this == AFTER_RANK ? List.of(tag) : List.of());
    }

    public Component suffix(Component rank, Component tag) {
        return DisplayParts.suffix(this == AFTER_NAME ? List.of(rank, tag) : List.of(rank));
    }
}
