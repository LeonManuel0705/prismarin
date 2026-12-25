// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.settings;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

public final class SettingRules {

    public static final String SOCIAL_PREFIX = "social.";

    private SettingRules() {
        throw new AssertionError();
    }

    public static boolean visible(String key, String permission, String module, Set<String> hidden,
                                  Predicate<String> permissions, Predicate<String> modules) {
        if (hidden.contains(key)) {
            return false;
        }
        if (!permission.isEmpty() && !permissions.test(permission)) {
            return false;
        }
        return module.isEmpty() || modules.test(module);
    }

    public static boolean socialVisible(String key, Set<String> hidden) {
        return !hidden.contains(SOCIAL_PREFIX + key);
    }

    public static List<String> groupOrder(List<String> registered, List<String> configured) {
        Set<String> ordered = new LinkedHashSet<>();
        for (String group : configured) {
            if (registered.contains(group)) {
                ordered.add(group);
            }
        }
        ordered.addAll(registered);
        return List.copyOf(ordered);
    }

    public static String group(String group, List<String> registered, String fallback) {
        return registered.contains(group) ? group : fallback;
    }
}
