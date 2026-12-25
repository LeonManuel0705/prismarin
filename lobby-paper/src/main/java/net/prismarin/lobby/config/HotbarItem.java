// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.config;

import java.util.Objects;

public record HotbarItem(String id, boolean enabled, int slot, String material, String hiddenMaterial,
                         String target, String permission) {

    public HotbarItem {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(material, "material");
        hiddenMaterial = hiddenMaterial == null ? "" : hiddenMaterial;
        target = target == null ? "" : target.strip();
        permission = permission == null ? "" : permission.strip();
    }

    public HotbarItem(String id, boolean enabled, int slot, String material, String hiddenMaterial, String target) {
        this(id, enabled, slot, material, hiddenMaterial, target, "");
    }
}
