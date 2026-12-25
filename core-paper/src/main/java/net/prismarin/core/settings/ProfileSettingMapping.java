// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.settings;

import java.util.Map;
import java.util.Optional;

public final class ProfileSettingMapping {

    private ProfileSettingMapping() {
        throw new AssertionError();
    }

    public static Optional<String> read(Map<String, String> settings, String key) {
        String value = settings.get(key);
        return value == null || value.isBlank() ? Optional.empty() : Optional.of(value.strip());
    }

    public static boolean write(Map<String, String> settings, String key, String option, String fallback) {
        String before = settings.get(key);
        if (option.equals(fallback)) {
            settings.remove(key);
            return before != null;
        }
        settings.put(key, option);
        return !option.equals(before);
    }
}
