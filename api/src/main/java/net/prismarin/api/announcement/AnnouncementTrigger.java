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
