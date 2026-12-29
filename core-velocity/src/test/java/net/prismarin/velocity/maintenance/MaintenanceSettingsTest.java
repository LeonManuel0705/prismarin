// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MaintenanceSettingsTest {

    @TempDir
    Path folder;

    @Test
    void theDefaultsAreWrittenWithComments() throws IOException {
        Path file = folder.resolve("maintenance.yml");

        MaintenanceSettings settings = MaintenanceSettings.load(file);

        assertEquals(MaintenanceSettings.defaults(), settings);
        assertEquals(new MaintenanceSettings(Set.of("build"), List.of(600_000L, 300_000L, 60_000L, 30_000L, 10_000L),
                1_200_000L, 600_000L, 60, 10, ZoneId.systemDefault(), Map.of(), List.of()), settings);
        String text = Files.readString(file);
        assertTrue(text.startsWith("# Maintenance of the network"), text);
        assertTrue(text.contains("# Kinds of maintenance for /maintenance on <kind>."), text);
        assertEquals(settings, MaintenanceSettings.load(file));
        assertEquals(text, Files.readString(file));
    }

    @Test
    void wrongValuesAreReportedAndLeftOut() throws IOException {
        Path file = folder.resolve("maintenance.yml");
        Files.writeString(file, """
                kinds: [Build, off, "two words", event]
                countdown: [10s, 2m, soon]
                boss-bar-seconds: 99999
                grace-seconds: -5
                timezone: Europe/Atlantis
                """);

        MaintenanceSettings settings = MaintenanceSettings.load(file);

        assertEquals(List.of("build", "event"), List.copyOf(settings.kinds()));
        assertEquals(List.of(120_000L, 10_000L), settings.countdown());
        assertEquals(3_600, settings.bossBarSeconds());
        assertEquals(0, settings.graceSeconds());
        assertEquals(ZoneId.systemDefault(), settings.zone());
        assertEquals(4, settings.problems().size(), settings.problems().toString());
    }

    @Test
    void theNoticeAndTheLockCanBeSwitchedOff() throws IOException {
        Path file = folder.resolve("maintenance.yml");
        Files.writeString(file, "join-notice: 1h30m\njoin-lock: 0\n");
        MaintenanceSettings settings = MaintenanceSettings.load(file);
        assertEquals(5_400_000L, settings.joinNotice());
        assertEquals(0L, settings.joinLock());
        assertEquals(List.of(), settings.problems());

        Files.writeString(file, "join-notice: off\njoin-lock: soon\n");
        settings = MaintenanceSettings.load(file);
        assertEquals(0L, settings.joinNotice());
        assertEquals(0L, settings.joinLock());
        assertEquals(1, settings.problems().size(), settings.problems().toString());
    }

    @Test
    void anEmptyCountdownStaysEmpty() throws IOException {
        Path file = folder.resolve("maintenance.yml");
        Files.writeString(file, "countdown: []\nkinds: []\ntimezone: Asia/Tokyo\n");

        MaintenanceSettings settings = MaintenanceSettings.load(file);

        assertEquals(List.of(), settings.countdown());
        assertEquals(Set.of(), settings.kinds());
        assertEquals(ZoneId.of("Asia/Tokyo"), settings.zone());
    }

    @Test
    void stopCommandsTakeOneCommandOrAListPerTarget() throws IOException {
        Path file = folder.resolve("maintenance.yml");
        Files.writeString(file, """
                stop-commands:
                  network: /save-all
                  group:BedWars: ["bw stop", "/save-all", " "]
                  server:bw-2: []
                  survival: stop
                """);

        MaintenanceSettings settings = MaintenanceSettings.load(file);

        assertEquals(List.of("save-all"), settings.stopCommands("survival", "survival"));
        assertEquals(List.of("bw stop", "save-all"), settings.stopCommands("BW-1", "bedwars"));
        assertEquals(List.of(), settings.stopCommands("bw-2", "bedwars"));
        assertEquals(List.of("save-all"), settings.stopCommands("no name", null));
        assertEquals(List.of("stop-commands: 'survival' is no target, use server:<name>, group:<name> or network"),
                settings.problems());
        String text = Files.readString(file);
        assertEquals(settings, MaintenanceSettings.load(file));
        assertEquals(text, Files.readString(file));
    }

    @Test
    void stopCommandsWithoutATargetAreReported() throws IOException {
        Path file = folder.resolve("maintenance.yml");
        Files.writeString(file, "stop-commands: save-all\n");

        MaintenanceSettings settings = MaintenanceSettings.load(file);

        assertEquals(Map.of(), settings.stopCommands());
        assertEquals(List.of("stop-commands: name the targets, for example network: save-all"), settings.problems());
    }

    @Test
    void aBrokenFileIsRefusedAndLeftAlone() throws IOException {
        Path file = folder.resolve("maintenance.yml");
        Files.writeString(file, "kinds: [build\ncountdown: {");

        assertThrows(IllegalStateException.class, () -> MaintenanceSettings.load(file));

        assertEquals("kinds: [build\ncountdown: {", Files.readString(file));
    }

    @Test
    void theWordsOfTheCommandAreNoKinds() {
        assertEquals(Set.of("on", "off", "in", "for", "until", "reason", "confirm", "network", "server", "group"),
                MaintenanceSettings.RESERVED);
    }
}
