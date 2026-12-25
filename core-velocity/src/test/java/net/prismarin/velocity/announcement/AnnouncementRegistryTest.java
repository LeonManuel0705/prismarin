// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.announcement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;
import net.prismarin.api.announcement.Announcement;
import net.prismarin.api.event.Subscription;
import org.junit.jupiter.api.Test;

class AnnouncementRegistryTest {

    private final AnnouncementRegistry registry = new AnnouncementRegistry();

    private static Announcement announcement(String id, String text) {
        return Announcement.of(id, "en", text);
    }

    private static List<String> ids(List<Announcement> announcements) {
        return announcements.stream().map(Announcement::id).toList();
    }

    private String text(String id) {
        return registry.find(id).orElseThrow().text(Locale.ENGLISH, Locale.ENGLISH);
    }

    @Test
    void pluginAnnouncementsComeAfterTheConfiguredOnes() {
        registry.configure(List.of(announcement("vote", "Vote"), announcement("discord", "Discord")));

        Subscription tip = registry.register(announcement("bedwars-tip", "Tip"));

        assertEquals(List.of("vote", "discord", "bedwars-tip"), ids(registry.all()));
        assertTrue(registry.fromPlugin("bedwars-tip"));
        assertFalse(registry.fromPlugin("vote"));
        assertEquals("Tip", text(" BedWars-Tip "));
        tip.unsubscribe();
        assertEquals(List.of("vote", "discord"), ids(registry.all()));
        assertTrue(registry.find("bedwars-tip").isEmpty());
        assertTrue(registry.find(null).isEmpty());
    }

    @Test
    void aPluginCannotReplaceAConfiguredAnnouncement() {
        registry.configure(List.of(announcement("vote", "Vote")));

        assertThrows(IllegalArgumentException.class, () -> registry.register(announcement("vote", "Other")));
        assertThrows(NullPointerException.class, () -> registry.register(null));
        assertEquals("Vote", text("vote"));
    }

    @Test
    void registeringAnIdAgainReplacesThePluginEntry() {
        Subscription first = registry.register(announcement("tip", "old"));
        Subscription second = registry.register(announcement("tip", "new"));

        assertEquals("new", text("tip"));
        first.unsubscribe();
        assertEquals("new", text("tip"));
        second.unsubscribe();
        assertTrue(registry.find("tip").isEmpty());
    }

    @Test
    void theFileWinsWhenAReloadBringsThePluginsId() {
        registry.register(announcement("tip", "plugin"));

        registry.configure(List.of(announcement("tip", "file")));

        assertEquals(1, registry.all().size());
        assertEquals("file", text("tip"));
        assertFalse(registry.fromPlugin("tip"));
        registry.configure(List.of());
        assertEquals("plugin", text("tip"));
        assertTrue(registry.fromPlugin("tip"));
    }

    @Test
    void onlyEnabledAnnouncementsRotate() {
        registry.configure(List.of(announcement("on", "On"), announcement("off", "Off").withEnabled(false)));
        registry.register(announcement("plugin-on", "On"));
        registry.register(announcement("plugin-off", "Off").withEnabled(false));

        assertEquals(List.of("on", "plugin-on"), ids(registry.enabled()));
        assertEquals(List.of("on", "off", "plugin-on", "plugin-off"), ids(registry.all()));
    }
}
