// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.jumppad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JumpPadsFileTest {

    @TempDir
    Path directory;

    @Test
    void aFreshFileShipsOnlyASwitchedOffCombination() throws IOException {
        Path file = directory.resolve(JumpPadsFile.FILE_NAME);

        JumpPadsFile pads = JumpPadsFile.load(file);

        assertTrue(pads.pads().isEmpty());
        assertEquals(1, pads.combinations().size());
        JumpPadCombination slime = pads.combinations().getFirst();
        assertFalse(slime.enabled());
        assertEquals("LIGHT_WEIGHTED_PRESSURE_PLATE", slime.plate());
        assertEquals("SLIME_BLOCK", slime.block());
        assertTrue(JumpPadIndex.of(pads.pads(), pads.combinations()).isEmpty());
        assertEquals(JumpPadsFile.DEFAULT_COOLDOWN_MILLIS, pads.cooldownMillis());
        assertEquals(JumpPadStyle.DEFAULT, pads.defaults());
        assertEquals(List.of(), pads.warnings());
        String text = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(text.startsWith("# Jump pads in the lobby"));
        assertTrue(text.contains("enabled: false"));
        assertEquals(1, JumpPadsFile.load(file).combinations().size());
    }

    @Test
    void placedPadsSurviveARestart() {
        Path file = directory.resolve(JumpPadsFile.FILE_NAME);
        JumpPadsFile pads = JumpPadsFile.load(file);
        JumpPad pad = new JumpPad("north", "lobby", 4, 65, -12, 179.96f,
                new JumpPadStyle(2.5, 1.25, "entity.breeze.jump", "none"));

        pads.put(pad);
        pads.save();
        JumpPadsFile reloaded = JumpPadsFile.load(file);

        assertEquals(Optional.of(pad), reloaded.pad("NORTH"));
        assertEquals(180.0f, reloaded.pad("north").orElseThrow().yaw());
        assertTrue(reloaded.taken("north"));
        JumpPadIndex index = JumpPadIndex.of(reloaded.pads(), reloaded.combinations());
        assertEquals(Optional.of(pad), index.at("lobby", 4, 65, -12));
        assertEquals(Optional.empty(), index.at("lobby", 4, 65, 12));
        assertTrue(reloaded.remove("north"));
        assertFalse(reloaded.remove("north"));
    }

    @Test
    void enabledCombinationsAreFoundByTheirBlocks() throws IOException {
        Path file = directory.resolve(JumpPadsFile.FILE_NAME);
        Files.writeString(file, """
                defaults:
                  power: 2.0
                combinations:
                  slime:
                    enabled: true
                    plate: light_weighted_pressure_plate
                    block: slime_block
                    height: 1.5
                  gold:
                    enabled: false
                    plate: HEAVY_WEIGHTED_PRESSURE_PLATE
                    block: GOLD_BLOCK
                """, StandardCharsets.UTF_8);

        JumpPadsFile pads = JumpPadsFile.load(file);
        JumpPadIndex index = JumpPadIndex.of(pads.pads(), pads.combinations());

        JumpPadCombination slime = index.combination("LIGHT_WEIGHTED_PRESSURE_PLATE", "SLIME_BLOCK").orElseThrow();
        assertEquals(2.0, slime.style().power());
        assertEquals(1.5, slime.style().height());
        assertEquals(Optional.empty(), index.combination("HEAVY_WEIGHTED_PRESSURE_PLATE", "GOLD_BLOCK"));
        assertEquals(Optional.empty(), index.combination("LIGHT_WEIGHTED_PRESSURE_PLATE", "STONE"));
        assertFalse(index.isEmpty());
    }

    @Test
    void mistakesFallBackAndBrokenPadsStayInTheFile() throws IOException {
        Path file = directory.resolve(JumpPadsFile.FILE_NAME);
        Files.writeString(file, """
                cooldown-millis: -5
                combinations:
                  half:
                    enabled: true
                    plate: STONE_PRESSURE_PLATE
                pads:
                  good:
                    world: lobby
                    x: 1
                    y: 64
                    z: 1
                    power: 9
                    sound: "Not A Sound"
                    particle: "cloud lots"
                  lost:
                    x: 1
                """, StandardCharsets.UTF_8);

        JumpPadsFile pads = JumpPadsFile.load(file);

        assertEquals(0, pads.cooldownMillis());
        JumpPad good = pads.pad("good").orElseThrow();
        assertEquals(JumpPadMath.MAX_SPEED, good.style().power());
        assertEquals(JumpPadStyle.DEFAULT.sound(), good.style().sound());
        assertEquals(JumpPadStyle.DEFAULT.particle(), good.style().particle());
        assertTrue(pads.combinations().isEmpty());
        assertEquals(List.of("good"), pads.pads().stream().map(JumpPad::id).toList());
        assertEquals(8, pads.warnings().size());
        assertTrue(pads.taken("lost"));
        String text = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(text.contains("half:"));
        assertTrue(text.contains("lost:"));
    }

    @Test
    void aPadWithAMistypedYawIsSkippedAndKeptAsWritten() throws IOException {
        Path file = directory.resolve(JumpPadsFile.FILE_NAME);
        Files.writeString(file, """
                pads:
                  typo:
                    world: lobby
                    x: 4
                    y: 65
                    z: 1
                    yaw: "90,5"
                """, StandardCharsets.UTF_8);

        JumpPadsFile pads = JumpPadsFile.load(file);

        assertTrue(pads.pad("typo").isEmpty());
        assertTrue(Files.readString(file, StandardCharsets.UTF_8).contains("90,5"));
    }

    @Test
    void aSkippedPadIsWrittenBackAsItWas() throws IOException {
        Path file = directory.resolve(JumpPadsFile.FILE_NAME);
        Files.writeString(file, """
                pads:
                  typo:
                    world: lobby
                    x: "4,5"
                    y: 65
                    z: 1
                """, StandardCharsets.UTF_8);

        JumpPadsFile pads = JumpPadsFile.load(file);

        assertTrue(pads.pad("typo").isEmpty());
        String text = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(text.contains("4,5"), text);
        assertFalse(text.contains("NaN"), text);
    }

    @Test
    void aSettingThatIsNoNumberUsesTheDefaultAndStaysInTheFile() throws IOException {
        Path file = directory.resolve(JumpPadsFile.FILE_NAME);
        Files.writeString(file, """
                cooldown-millis: "1,5s"
                fall-protection-seconds: 12
                """, StandardCharsets.UTF_8);

        JumpPadsFile pads = JumpPadsFile.load(file);
        pads.put(new JumpPad("north", "lobby", 4, 65, -12, 0.0f, JumpPadStyle.DEFAULT));
        pads.save();

        assertEquals(JumpPadsFile.DEFAULT_COOLDOWN_MILLIS, pads.cooldownMillis());
        assertEquals(12, pads.fallProtectionSeconds());
        assertEquals(List.of("cooldown-millis: '1,5s' is no whole number, using 800"), pads.warnings());
        String text = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(text.contains("1,5s"), text);
        assertFalse(text.contains("cooldown-millis: 800"), text);
        JumpPadsFile reloaded = JumpPadsFile.load(file);
        assertEquals(pads.warnings(), reloaded.warnings());
        assertTrue(reloaded.pad("north").isPresent());
    }

    @Test
    void anUnreadableFileIsLeftAlone() throws IOException {
        Path file = directory.resolve(JumpPadsFile.FILE_NAME);
        String broken = "pads: {broken\n";
        Files.writeString(file, broken, StandardCharsets.UTF_8);

        JumpPadsFile pads = JumpPadsFile.load(file);
        pads.put(new JumpPad("new", "lobby", 0, 0, 0, 0.0f, null));
        pads.save();

        assertFalse(pads.readable());
        assertTrue(pads.combinations().isEmpty());
        assertEquals(broken, Files.readString(file, StandardCharsets.UTF_8));
    }
}
