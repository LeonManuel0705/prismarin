// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.kyori.adventure.sound.Sound;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsFileTest {

    @TempDir
    Path directory;

    @Test
    void theDefaultsAreWrittenWithComments() throws IOException {
        Path file = directory.resolve(SettingsFile.FILE_NAME);

        SettingsFile settings = SettingsFile.load(file);

        assertTrue(settings.problems().isEmpty(), settings.problems().toString());
        Sound sound = settings.sound().orElseThrow();
        assertEquals("minecraft:block.note_block.pling", sound.name().asString());
        assertEquals(0.5f, sound.volume());
        assertEquals(1.6f, sound.pitch());
        assertEquals(List.of("social", "chat", "game"), settings.groupOrder());
        assertEquals(Set.of(), settings.hidden());
        String written = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(written.startsWith("# The settings menu, /settings"), written);
        assertTrue(written.contains("# Settings left out of the menu"), written);
        assertTrue(written.contains("hidden:"), written);
        assertEquals(settings, SettingsFile.load(file));
        assertEquals(written, Files.readString(file, StandardCharsets.UTF_8));
        assertEquals(settings, SettingsFile.defaults());
    }

    @Test
    void ownValuesAreRead() throws IOException {
        Path file = write("""
                sound:
                  key: Minecraft:UI.Button.Click
                  volume: 1
                  pitch: "0.8"
                group-order: [chat, Social]
                hidden:
                  - Announcements
                  - social.jump
                """);

        SettingsFile settings = SettingsFile.load(file);

        assertTrue(settings.problems().isEmpty(), settings.problems().toString());
        Sound sound = settings.sound().orElseThrow();
        assertEquals("minecraft:ui.button.click", sound.name().asString());
        assertEquals(1f, sound.volume());
        assertEquals(0.8f, sound.pitch());
        assertEquals(List.of("chat", "social"), settings.groupOrder());
        assertEquals(Set.of("announcements", "social.jump"), settings.hidden());
    }

    @Test
    void theSoundCanBeSwitchedOff() throws IOException {
        assertEquals(Optional.empty(), SettingsFile.load(write("sound: false\n")).sound());
        assertEquals(Optional.empty(), SettingsFile.load(write("sound:\n  key: \"\"\n")).sound());
    }

    @Test
    void mistakesAreReportedAndReplaced() throws IOException {
        SettingsFile settings = SettingsFile.load(write("""
                sound:
                  key: "not a key"
                  volume: 3
                  pitch: loud
                group-order: {social: 1}
                hidden: [mentions, "bad key!"]
                """));

        assertEquals(5, settings.problems().size(), settings.problems().toString());
        Sound sound = settings.sound().orElseThrow();
        assertEquals("minecraft:block.note_block.pling", sound.name().asString());
        assertEquals(1f, sound.volume());
        assertEquals(1.6f, sound.pitch());
        assertEquals(List.of(), settings.groupOrder());
        assertEquals(Set.of("mentions"), settings.hidden());
    }

    @Test
    void aBrokenFileKeepsItsTextAndTheDefaultsApply() throws IOException {
        String broken = "hidden: [mentions\n";
        Path file = write(broken);

        SettingsFile settings = SettingsFile.load(file);

        assertEquals(1, settings.problems().size());
        assertEquals(SettingsFile.defaults().groupOrder(), settings.groupOrder());
        assertEquals(broken, Files.readString(file, StandardCharsets.UTF_8));
    }

    private Path write(String text) throws IOException {
        Path file = directory.resolve(SettingsFile.FILE_NAME);
        Files.writeString(file, text, StandardCharsets.UTF_8);
        return file;
    }
}
