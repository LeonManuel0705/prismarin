// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.announcement;

import java.util.Locale;

public enum AnnouncementTrigger {
    ROTATION,
    COMMAND,
    API;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
