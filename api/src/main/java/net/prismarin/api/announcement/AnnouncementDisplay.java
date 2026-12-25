// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.announcement;

import java.util.Locale;
import java.util.Optional;

public enum AnnouncementDisplay {
    CHAT,
    ACTION_BAR,
    BOSS_BAR,
    TITLE;

    public String id() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    public static Optional<AnnouncementDisplay> byId(String id) {
        String wanted = compact(id);
        for (AnnouncementDisplay display : values()) {
            if (compact(display.id()).equals(wanted)) {
                return Optional.of(display);
            }
        }
        return Optional.empty();
    }

    private static String compact(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder letters = new StringBuilder();
        for (char character : value.strip().toLowerCase(Locale.ROOT).toCharArray()) {
            if (character != '-' && character != '_' && character != ' ') {
                letters.append(character);
            }
        }
        return letters.toString();
    }
}
