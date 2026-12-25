// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.mention;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import net.kyori.adventure.sound.Sound;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MentionSettingsTest {

    @TempDir
    Path directory;

    @Test
    void theDefaultsAreWrittenWithComments() throws IOException {
        Path file = directory.resolve(MentionSettings.FILE_NAME);

        MentionSettings settings = MentionSettings.load(file);

        assertTrue(settings.problems().isEmpty(), settings.problems().toString());
        assertEquals(new MentionRules(false, 3, 5, true, "everyone"), settings.rules());
        assertEquals(Duration.ofSeconds(3), settings.cooldown());
        assertEquals("<brand_accent><b>%mention%</b></brand_accent>", settings.highlight());
        Sound sound = settings.sound().orElseThrow();
        assertEquals("minecraft:block.note_block.pling", sound.name().asString());
        assertEquals(0.8f, sound.volume());
        assertEquals(1.6f, sound.pitch());
        assertTrue(settings.actionBar());
        String written = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(written.startsWith("# Chat mentions."), written);
        assertTrue(written.contains("require-at: false"), written);
        assertTrue(written.contains("# Needs the permission prismarin.mentions.everyone."), written);
        assertEquals(settings, MentionSettings.load(file));
        assertEquals(written, Files.readString(file, StandardCharsets.UTF_8));
        assertEquals(settings, MentionSettings.defaults());
    }

    @Test
    void ownValuesAreRead() throws IOException {
        Path file = write("""
                require-at: true
                min-length: 4
                max-targets: 2
                cooldown-seconds: 1.5
                highlight: "<red>%mention%</red>"
                sound:
                  key: Minecraft:Entity.Experience_Orb.Pickup
                  volume: 0.5
                  pitch: "2"
                action-bar: false
                everyone:
                  enabled: false
                  word: "@alle"
                """);

        MentionSettings settings = MentionSettings.load(file);

        assertTrue(settings.problems().isEmpty(), settings.problems().toString());
        assertEquals(new MentionRules(true, 4, 2, false, "alle"), settings.rules());
        assertEquals(Duration.ofMillis(1_500), settings.cooldown());
        assertEquals("<red>%mention%</red>", settings.highlight());
        Sound sound = settings.sound().orElseThrow();
        assertEquals("minecraft:entity.experience_orb.pickup", sound.name().asString());
        assertEquals(0.5f, sound.volume());
        assertEquals(2.0f, sound.pitch());
        assertFalse(settings.actionBar());
    }

    @Test
    void aBrokenFileKeepsItsTextAndTheDefaultsApply() throws IOException {
        String broken = "require-at: [true\nmin-length: 4\n";
        Path file = write(broken);

        MentionSettings settings = MentionSettings.load(file);

        assertEquals(1, settings.problems().size(), settings.problems().toString());
        assertTrue(settings.problems().getFirst().startsWith("mentions.yml could not be read, using the defaults"));
        assertEquals(MentionSettings.defaults().rules(), settings.rules());
        assertEquals(MentionSettings.defaults().sound(), settings.sound());
        assertEquals(broken, Files.readString(file, StandardCharsets.UTF_8));
    }

    @Test
    void wrongValuesAreReportedAndReplaced() throws IOException {
        Path file = write("""
                require-at: maybe
                min-length: abc
                max-targets: 0
                cooldown-seconds: -5
                highlight: "<red>name</red>"
                sound:
                  key: BLOCK NOTE
                  volume: 5
                  pitch: 1
                everyone:
                  word: two words
                """);

        MentionSettings settings = MentionSettings.load(file);

        assertEquals(8, settings.problems().size(), settings.problems().toString());
        assertEquals(new MentionRules(false, 3, 1, true, "everyone"), settings.rules());
        assertEquals(Duration.ZERO, settings.cooldown());
        assertEquals("<brand_accent><b>%mention%</b></brand_accent>", settings.highlight());
        Sound sound = settings.sound().orElseThrow();
        assertEquals("minecraft:block.note_block.pling", sound.name().asString());
        assertEquals(1.0f, sound.volume());
        assertEquals(1.0f, sound.pitch());
        assertTrue(settings.problems().stream().anyMatch(problem -> problem.startsWith("max-targets 0 is outside")));
        assertTrue(settings.problems().stream().anyMatch(problem -> problem.startsWith("min-length 'abc'")));
    }

    @Test
    void soundAndEveryoneCanBeSwitchedOffAsAWhole() throws IOException {
        Path file = write("""
                sound: false
                everyone: off
                highlight: ""
                """);

        MentionSettings settings = MentionSettings.load(file);

        assertTrue(settings.problems().isEmpty(), settings.problems().toString());
        assertTrue(settings.sound().isEmpty());
        assertFalse(settings.rules().everyoneEnabled());
        assertEquals("", settings.highlight());
        String written = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(written.contains("sound: false"), written);
        assertFalse(written.contains("note_block"), written);
    }

    @Test
    void anEmptySoundKeyPlaysNothing() throws IOException {
        Path file = write("""
                sound:
                  key: ""
                """);

        MentionSettings settings = MentionSettings.load(file);

        assertTrue(settings.problems().isEmpty(), settings.problems().toString());
        assertTrue(settings.sound().isEmpty());
    }

    private Path write(String content) throws IOException {
        Path file = directory.resolve(MentionSettings.FILE_NAME);
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }
}
