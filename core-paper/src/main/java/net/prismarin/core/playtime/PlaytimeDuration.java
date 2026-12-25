// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.shared.text.Numbers;

public final class PlaytimeDuration {

    public static final String HOURS = "playtime.time.hours";
    public static final String MINUTES = "playtime.time.minutes";
    public static final String SECONDS = "playtime.time.seconds";

    public record Parts(long hours, long minutes, long seconds) {

        public String key() {
            if (hours > 0L) {
                return HOURS;
            }
            return minutes > 0L ? MINUTES : SECONDS;
        }
    }

    private PlaytimeDuration() {
        throw new AssertionError();
    }

    public static Parts of(long seconds) {
        long safe = Math.max(0L, seconds);
        return new Parts(safe / 3_600L, safe % 3_600L / 60L, safe % 60L);
    }

    public static Component render(LocaleService locale, long seconds, Locale language) {
        Parts parts = of(seconds);
        return locale.render(parts.key(), language,
                Placeholder.unparsed("hours", Numbers.format(parts.hours(), language)),
                Placeholder.unparsed("minutes", Numbers.format(parts.minutes(), language)),
                Placeholder.unparsed("seconds", Numbers.format(parts.seconds(), language)));
    }
}
