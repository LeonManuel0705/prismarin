// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.api.settings;

import java.util.Objects;
import java.util.regex.Pattern;
import org.bukkit.Material;

public record SettingGroup(String key, int order, Material icon, SettingText name) {

    public static final Pattern KEY = Pattern.compile("[a-z0-9][a-z0-9_-]{0,31}");

    public SettingGroup {
        if (key == null || !KEY.matcher(key).matches()) {
            throw new IllegalArgumentException("group key '" + key + "' must match " + KEY.pattern());
        }
        Objects.requireNonNull(icon, "icon");
        Objects.requireNonNull(name, "name");
    }

    public static SettingGroup of(String key, int order, Material icon) {
        return new SettingGroup(key, order, icon, SettingText.key("settings.group." + key));
    }
}
